// Runs inside the Shizuku user-service process (UID 2000 / shell). Opens the two Joy-Cons'
// /dev/input/eventX nodes directly and EVIOCGRAB's them — this bypasses Android's normal
// focus-gated InputDispatcher entirely, which is the only reason a merge that works while some
// other app (a game) holds focus is possible without root. See the README for exactly which
// SELinux policies this depends on and what happens when they block it.

#include <jni.h>
#include <android/log.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <dirent.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <poll.h>
#include <cerrno>
#include <cstring>
#include <cmath>
#include <string>
#include <sstream>
#include <vector>
#include <map>
#include <mutex>
#include <thread>
#include <atomic>
#include <set>
#include <chrono>
#include <fstream>
#include <iomanip>
#include <sys/socket.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <csignal>

#define LOG_TAG "joyncon_native"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int VENDOR_NINTENDO = 0x057e;
constexpr int PRODUCT_JOYCON_L = 0x2006;
constexpr int PRODUCT_JOYCON_R = 0x2007;
constexpr int ROLE_LEFT = 0;
constexpr int ROLE_RIGHT = 1;

std::string json_escape(const std::string &in) {
    std::string out;
    out.reserve(in.size());
    for (char c : in) {
        if (c == '"' || c == '\\') out += '\\';
        if ((unsigned char) c < 0x20) continue;
        out += c;
    }
    return out;
}

struct AbsInfoCache {
    int minVal = 0;
    int maxVal = 0;
    bool known = false;
};

struct DeviceCtx {
    std::atomic<int> fd{-1};
    std::atomic<bool> grabbed{false};
    std::atomic<bool> running{false};
    std::string name;
    std::string rawCodesJson = "[]";
    std::map<int, AbsInfoCache> absInfo;
    std::map<int, bool> absArmed; // configurator: stick must return to centre before it records again
    std::thread th;
};

struct StickCal {
    int deadzonePercent = 12;
    bool invertX = false;
    bool invertY = false;
};

struct MapEntry {
    int role;      // 0 = LEFT, 1 = RIGHT
    int rawType;   // 0 = KEY, 1 = ABS
    int rawCode;
    std::string output;
};

enum class OutKind { KEY, DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT, STICK_LX, STICK_LY, STICK_RX, STICK_RY,
                      TRIGGER_L_AXIS, TRIGGER_R_AXIS };

struct OutputSpec {
    OutKind kind;
    int keyCode = 0;
};

DeviceCtx g_left, g_right;
std::mutex g_state_mutex;

int g_uinput_fd = -1;
std::atomic<bool> g_uinput_active{false};
std::string g_last_error;

std::vector<MapEntry> g_mapping;
StickCal g_leftCal, g_rightCal;
std::mutex g_mapping_mutex;

std::atomic<bool> g_dpad_up{false}, g_dpad_down{false}, g_dpad_left{false}, g_dpad_right{false};

std::atomic<bool> g_supervisor_running{false};

// Axis layout of the virtual gamepad.
//  ANDROID (default): right stick -> ABS_Z/ABS_RZ, ZL/ZR -> ABS_BRAKE/ABS_GAS. This is what Android's
//    input stack, SDL and Steam Link read as "right stick" and "triggers" for a generic gamepad.
//  LINUX: right stick -> ABS_RX/ABS_RY, ZL/ZR -> ABS_Z/ABS_RZ (the original layout). On Android that
//    made the triggers show up AS the right stick, and the real right stick was ignored.
// Controller translation profiles. Each one gives the virtual gamepad a real controller's identity
// (vendor/product/version) so Android loads that controller's key-layout file, and emits exactly the
// codes that layout expects. Verified against AOSP frameworks/base/data/keyboards:
//   EMULATOR  generic id  -> Generic.kl : right stick Z/RZ, triggers GAS/BRAKE, X=0x133 Y=0x134
//   XBOX      045e:028e   -> Vendor_045e_Product_028e.kl : right stick RX/RY, triggers Z/RZ
//   PS4       054c:09cc v8111 -> ..._09cc_Version_8111.kl : like XBOX but X=0x134(square) Y=0x133(triangle)
//   PS5       054c:0ce6   -> ..._0ce6.kl (needs CONFIG_HID_PLAYSTATION, same as PS4) or, without it,
//                            ..._0ce6_fallback.kl : raw codes 304-317, right stick Z/RZ, triggers RX/RY
//   LINUX     generic id, right stick RX/RY, triggers Z/RZ (old "Linux" axis layout, kept for compatibility)
//   XBOXONE   045e:02ea   -> Vendor_045e_Product_02ea.kl : same codes as XBOX (View=314, Menu=315, Guide=316)
//   DINPUT    046d:c216   -> Vendor_046d_Product_c216.kl (Logitech Dual Action, the classic DirectInput pad):
//                            joystick buttons 0x120-0x12b, right stick Z/RZ, triggers are buttons only,
//                            no Guide button exists, Select (0x128) is Android BACK
//   SWITCHPRO 057e:2009   -> Vendor_057e_Product_2009.kl : face codes read by position (0x133 = Y, 0x134 = X),
//                            right stick RX/RY, triggers are buttons only (0x138/0x139),
//                            BTN_Z (0x135, Capture on a real pad) = BUTTON_MODE, BTN_MODE (0x13c) = Android HOME
//   WIIU      057e:0330   -> no AOSP layout file, so Generic.kl: Android layout (right stick Z/RZ), digital triggers
//   DS3       054c:0268 v0x8111 -> Vendor_054c_Product_0268_Version_8111.kl : same codes as PS4
// Home always goes out as BTN_MODE, which every one of those layouts maps to BUTTON_MODE (Guide / Steam / PS).
enum Profile { P_EMULATOR = 0, P_XBOX = 1, P_PS4 = 2, P_PS5 = 3, P_LINUX = 4, P_XBOXONE = 5, P_DINPUT = 6,
               P_SWITCHPRO = 7, P_WIIU = 8, P_DS3 = 9 };
// L_NINTENDO: right stick RX/RY, digital triggers. L_ANDROID_DIGITAL: right stick Z/RZ, digital triggers.
enum Layout { L_ANDROID = 0, L_LINUX = 1, L_SONYRAW = 2, L_DINPUT = 3, L_NINTENDO = 4, L_ANDROID_DIGITAL = 5 };

// Guided-setup capture lock: while set, presses are still recorded for the configurator but nothing is sent
// to the virtual gamepad, so B (= Android Back) / Home can't throw the user out of the app mid-mapping.
std::atomic<bool> g_capture_only{false};

std::atomic<int> g_want_profile{P_EMULATOR};
std::atomic<bool> g_ps5_fallback{false};          // set by root mode after reading /proc/config.gz
std::atomic<int> g_cur_profile{P_EMULATOR};        // what the current uinput device was created as
std::atomic<bool> g_cur_fallback{false};
std::mutex g_emit_mutex;                           // serialises writes vs. uinput re-creation

// ---- Gyro / accelerometer passthrough ----
// hid-nintendo gives every Joy-Con a second evdev node, "<name> IMU", that carries the motion sensors
// (accel ABS_X/Y/Z, gyro ABS_RX/RY/RZ, MSC_TIMESTAMP, INPUT_PROP_ACCELEROMETER). We grab the chosen
// Joy-Con's IMU node and re-emit it on a second virtual device that has exactly the same
// bus/vendor/product/version and phys as the virtual pad. Android's InputReader treats nodes whose
// bus, vendor, product, version, uniqueId and location all match as ONE InputDevice, so games see the
// pad's gyro through InputDevice.getSensorManager().
enum GyroSource { G_OFF = 0, G_LEFT = 1, G_RIGHT = 2 };
std::atomic<int> g_gyro_src{G_RIGHT};
std::atomic<int> g_imu_role{-1};
int g_imu_uinput_fd = -1;                          // virtual IMU, guarded by g_imu_mutex
std::mutex g_imu_mutex;
struct input_absinfo g_imu_abs[6];                 // ABS_X, ABS_Y, ABS_Z, ABS_RX, ABS_RY, ABS_RZ of the source
const int IMU_AXES[6] = {ABS_X, ABS_Y, ABS_Z, ABS_RX, ABS_RY, ABS_RZ};
struct input_id g_pad_id{};                        // identity of the current virtual pad
std::string g_pad_name;
const char *VIRTUAL_PHYS = "joyncon/virtual-pad0"; // shared by pad + IMU so Android joins them

int profile_from_name(const std::string &n, const std::string &legacyLayout) {
    if (n == "XBOX") return P_XBOX;
    if (n == "PS4") return P_PS4;
    if (n == "PS5") return P_PS5;
    if (n == "XBOXONE") return P_XBOXONE;
    if (n == "DINPUT") return P_DINPUT;
    if (n == "SWITCHPRO") return P_SWITCHPRO;
    if (n == "WIIU") return P_WIIU;
    if (n == "DS3") return P_DS3;
    if (n == "EMULATOR") return P_EMULATOR;
    return legacyLayout == "LINUX" ? P_LINUX : P_EMULATOR;
}

const char *profile_label(int p) {
    switch (p) {
        case P_XBOX: return "XBOX";
        case P_PS4: return "PS4";
        case P_PS5: return "PS5";
        case P_LINUX: return "LINUX";
        case P_XBOXONE: return "XBOXONE";
        case P_DINPUT: return "DINPUT";
        case P_SWITCHPRO: return "SWITCHPRO";
        case P_WIIU: return "WIIU";
        case P_DS3: return "DS3";
        default: return "EMULATOR";
    }
}

Layout layout_for(int profile, bool fallback) {
    switch (profile) {
        case P_XBOX: case P_XBOXONE: case P_PS4: case P_DS3: case P_LINUX: return L_LINUX;
        case P_DINPUT: return L_DINPUT;
        case P_SWITCHPRO: return L_NINTENDO;
        case P_WIIU: return L_ANDROID_DIGITAL;
        case P_PS5: return fallback ? L_SONYRAW : L_LINUX;
        default: return L_ANDROID;
    }
}

/** Key code to emit for a standard (Linux) button code under the active profile. */
int translate_key(int stdCode) {
    int p = g_cur_profile.load();
    bool fb = g_cur_fallback.load();
    if (p == P_DINPUT) {
        switch (stdCode) { // Vendor_046d_Product_c216.kl
            case BTN_NORTH: return 0x120;  // our X  -> BUTTON_X
            case BTN_SOUTH: return 0x121;  // our A  -> BUTTON_A
            case BTN_EAST: return 0x122;   // our B  -> BUTTON_B
            case BTN_WEST: return 0x123;   // our Y  -> BUTTON_Y
            case BTN_TL: return 0x124;
            case BTN_TR: return 0x125;
            case BTN_TL2: return 0x126;
            case BTN_TR2: return 0x127;
            case BTN_SELECT: return 0x128; // -> BACK
            case BTN_START: return 0x129;
            case BTN_THUMBL: return 0x12a;
            case BTN_THUMBR: return 0x12b;
            case BTN_MODE: return 0x12c;   // no Guide on a DirectInput pad: generic extra button
            case BTN_Z: return 0x12d;
            default: return stdCode;
        }
    }
    if (p == P_SWITCHPRO) {
        switch (stdCode) { // Vendor_057e_Product_2009.kl
            case BTN_MODE: return BTN_Z;  // our Guide -> 0x135 -> BUTTON_MODE
            case BTN_Z: return BTN_MODE;  // our Share/Misc -> 0x13c -> Android HOME (what a real Pro's Home does)
            default: return stdCode;
        }
    }
    if (p == P_PS5 && fb) {
        switch (stdCode) { // Vendor_054c_Product_0ce6_fallback.kl
            case BTN_WEST: return 304;   // square   -> BUTTON_X
            case BTN_SOUTH: return 305;  // cross    -> BUTTON_A
            case BTN_EAST: return 306;   // circle   -> BUTTON_B
            case BTN_NORTH: return 307;  // triangle -> BUTTON_Y
            case BTN_TL: return 308;
            case BTN_TR: return 309;
            case BTN_TL2: return 310;
            case BTN_TR2: return 311;
            case BTN_SELECT: return 312;
            case BTN_START: return 313;
            case BTN_THUMBL: return 314;
            case BTN_THUMBR: return 315;
            case BTN_MODE: return 316;
            case BTN_Z: return 317;      // capture -> BUTTON_1 (touchpad click on a real pad)
            default: return stdCode;
        }
    }
    return stdCode;
}

/** Output button -> standard code. PlayStation layouts read X/Y by position (square = X = west). */
int std_code_for_output(int tableCode) {
    int p = g_cur_profile.load();
    if (p == P_PS4 || p == P_PS5 || p == P_DS3 || p == P_SWITCHPRO) {
        if (tableCode == BTN_NORTH) return BTN_WEST;  // our BUTTON_X -> square
        if (tableCode == BTN_WEST) return BTN_NORTH;  // our BUTTON_Y -> triangle
    }
    return tableCode;
}

int stick_rx_code() { Layout l = layout_for(g_cur_profile.load(), g_cur_fallback.load()); return (l == L_LINUX || l == L_NINTENDO) ? ABS_RX : ABS_Z; }
int stick_ry_code() { Layout l = layout_for(g_cur_profile.load(), g_cur_fallback.load()); return (l == L_LINUX || l == L_NINTENDO) ? ABS_RY : ABS_RZ; }
bool digital_triggers(Layout l) { return l == L_DINPUT || l == L_NINTENDO || l == L_ANDROID_DIGITAL; }
/** Trigger axis code, or -1 when the profile has digital triggers only (DirectInput, Switch Pro, Wii U Pro). */
int trigger_l_code() {
    Layout l = layout_for(g_cur_profile.load(), g_cur_fallback.load());
    if (digital_triggers(l)) return -1;
    return l == L_ANDROID ? ABS_BRAKE : (l == L_LINUX ? ABS_Z : ABS_RX);
}
int trigger_r_code() {
    Layout l = layout_for(g_cur_profile.load(), g_cur_fallback.load());
    if (digital_triggers(l)) return -1;
    return l == L_ANDROID ? ABS_GAS : (l == L_LINUX ? ABS_RZ : ABS_RY);
}

// Last deliberate raw input (button press / stick pushed past 60%), for the guided configurator.
struct LastRaw { long seq = 0; int role = 0; int type = 0; int code = 0; int dir = 0; };
LastRaw g_last_raw;
std::thread g_supervisor_thread;

const std::map<std::string, OutputSpec> &output_table() {
    static const std::map<std::string, OutputSpec> table = {
        {"BUTTON_A", {OutKind::KEY, BTN_SOUTH}},
        {"BUTTON_B", {OutKind::KEY, BTN_EAST}},
        {"BUTTON_X", {OutKind::KEY, BTN_NORTH}},
        {"BUTTON_Y", {OutKind::KEY, BTN_WEST}},
        {"BUMPER_L", {OutKind::KEY, BTN_TL}},
        {"BUMPER_R", {OutKind::KEY, BTN_TR}},
        {"TRIGGER_ZL", {OutKind::KEY, BTN_TL2}},
        {"TRIGGER_ZR", {OutKind::KEY, BTN_TR2}},
        {"TRIGGER_ZL_AXIS", {OutKind::TRIGGER_L_AXIS, 0}},
        {"TRIGGER_ZR_AXIS", {OutKind::TRIGGER_R_AXIS, 0}},
        {"BUTTON_MINUS", {OutKind::KEY, BTN_SELECT}},
        {"BUTTON_PLUS", {OutKind::KEY, BTN_START}},
        {"BUTTON_HOME", {OutKind::KEY, BTN_MODE}},
        {"BUTTON_CAPTURE", {OutKind::KEY, BTN_Z}},
        {"STICK_L_CLICK", {OutKind::KEY, BTN_THUMBL}},
        {"STICK_R_CLICK", {OutKind::KEY, BTN_THUMBR}},
        {"RAIL_SL_LEFT", {OutKind::KEY, BTN_TRIGGER_HAPPY1}},
        {"RAIL_SR_LEFT", {OutKind::KEY, BTN_TRIGGER_HAPPY2}},
        {"RAIL_SL_RIGHT", {OutKind::KEY, BTN_TRIGGER_HAPPY3}},
        {"RAIL_SR_RIGHT", {OutKind::KEY, BTN_TRIGGER_HAPPY4}},
        {"DPAD_UP", {OutKind::DPAD_UP, 0}},
        {"DPAD_DOWN", {OutKind::DPAD_DOWN, 0}},
        {"DPAD_LEFT", {OutKind::DPAD_LEFT, 0}},
        {"DPAD_RIGHT", {OutKind::DPAD_RIGHT, 0}},
        {"LEFT_STICK_X", {OutKind::STICK_LX, 0}},
        {"LEFT_STICK_Y", {OutKind::STICK_LY, 0}},
        {"RIGHT_STICK_X", {OutKind::STICK_RX, 0}},
        {"RIGHT_STICK_Y", {OutKind::STICK_RY, 0}},
    };
    return table;
}

bool output_spec_for(const std::string &name, OutputSpec &out) {
    auto &table = output_table();
    auto it = table.find(name);
    if (it == table.end()) return false;
    out = it->second;
    return true;
}

std::string key_name(int code) {
    static const std::map<int, std::string> names = {
        {BTN_SOUTH, "BTN_SOUTH"}, {BTN_EAST, "BTN_EAST"}, {BTN_C, "BTN_C"}, {BTN_NORTH, "BTN_NORTH"},
        {BTN_WEST, "BTN_WEST"}, {BTN_Z, "BTN_Z"}, {BTN_TL, "BTN_TL"}, {BTN_TR, "BTN_TR"},
        {BTN_TL2, "BTN_TL2"}, {BTN_TR2, "BTN_TR2"}, {BTN_SELECT, "BTN_SELECT"}, {BTN_START, "BTN_START"},
        {BTN_MODE, "BTN_MODE"}, {BTN_THUMBL, "BTN_THUMBL"}, {BTN_THUMBR, "BTN_THUMBR"},
        {BTN_DPAD_UP, "BTN_DPAD_UP"}, {BTN_DPAD_DOWN, "BTN_DPAD_DOWN"}, {BTN_DPAD_LEFT, "BTN_DPAD_LEFT"},
        {BTN_DPAD_RIGHT, "BTN_DPAD_RIGHT"}, {BTN_TRIGGER_HAPPY1, "BTN_TRIGGER_HAPPY1"},
        {BTN_TRIGGER_HAPPY2, "BTN_TRIGGER_HAPPY2"}, {BTN_TRIGGER_HAPPY3, "BTN_TRIGGER_HAPPY3"},
        {BTN_TRIGGER_HAPPY4, "BTN_TRIGGER_HAPPY4"},
    };
    auto it = names.find(code);
    if (it != names.end()) return it->second;
    return "KEY_" + std::to_string(code);
}

std::string abs_name(int code) {
    static const std::map<int, std::string> names = {
        {ABS_X, "ABS_X"}, {ABS_Y, "ABS_Y"}, {ABS_Z, "ABS_Z"}, {ABS_RX, "ABS_RX"}, {ABS_RY, "ABS_RY"},
        {ABS_RZ, "ABS_RZ"}, {ABS_HAT0X, "ABS_HAT0X"}, {ABS_HAT0Y, "ABS_HAT0Y"},
    };
    auto it = names.find(code);
    if (it != names.end()) return it->second;
    return "ABS_" + std::to_string(code);
}

std::string extract_str(const std::string &s, const std::string &key) {
    auto pos = s.find("\"" + key + "\":\"");
    if (pos == std::string::npos) return "";
    pos += key.size() + 4;
    auto end = s.find('"', pos);
    if (end == std::string::npos) return "";
    return s.substr(pos, end - pos);
}

long extract_int(const std::string &s, const std::string &key) {
    auto pos = s.find("\"" + key + "\":");
    if (pos == std::string::npos) return 0;
    pos += key.size() + 3;
    size_t end = pos;
    while (end < s.size() && (isdigit((unsigned char) s[end]) || s[end] == '-')) end++;
    if (end == pos) return 0;
    return strtol(s.substr(pos, end - pos).c_str(), nullptr, 10);
}

bool extract_bool(const std::string &s, const std::string &key) {
    auto pos = s.find("\"" + key + "\":");
    if (pos == std::string::npos) return false;
    pos += key.size() + 3;
    return s.compare(pos, 4, "true") == 0;
}

void parse_mapping(const std::string &json) {
    std::vector<MapEntry> newMapping;
    auto entriesPos = json.find("\"entries\":[");
    if (entriesPos != std::string::npos) {
        size_t i = entriesPos + strlen("\"entries\":[");
        int depth = 0;
        size_t objStart = std::string::npos;
        while (i < json.size()) {
            char c = json[i];
            if (c == '{') {
                if (depth == 0) objStart = i;
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && objStart != std::string::npos) {
                    std::string obj = json.substr(objStart, i - objStart + 1);
                    MapEntry e{};
                    e.role = (extract_str(obj, "role") == "RIGHT") ? ROLE_RIGHT : ROLE_LEFT;
                    e.rawType = (extract_str(obj, "rawType") == "ABS") ? 1 : 0;
                    e.rawCode = (int) extract_int(obj, "rawCode");
                    e.output = extract_str(obj, "output");
                    newMapping.push_back(e);
                    objStart = std::string::npos;
                }
            } else if (c == ']' && depth == 0) {
                break;
            }
            i++;
        }
    }

    auto parse_cal = [&](const std::string &key) {
        StickCal cal;
        auto pos = json.find("\"" + key + "\":{");
        if (pos != std::string::npos) {
            auto end = json.find('}', pos);
            if (end != std::string::npos) {
                std::string chunk = json.substr(pos, end - pos + 1);
                cal.deadzonePercent = (int) extract_int(chunk, "deadzone");
                cal.invertX = extract_bool(chunk, "invertX");
                cal.invertY = extract_bool(chunk, "invertY");
            }
        }
        return cal;
    };
    StickCal lc = parse_cal("leftCal");
    StickCal rc = parse_cal("rightCal");

    g_want_profile = profile_from_name(extract_str(json, "profile"), extract_str(json, "axisLayout"));
    g_ps5_fallback = extract_bool(json, "ps5Fallback");
    {
        std::string g = extract_str(json, "gyro");
        g_gyro_src = (g == "OFF") ? G_OFF : (g == "LEFT") ? G_LEFT : G_RIGHT;
    }

    std::lock_guard<std::mutex> lock(g_mapping_mutex);
    g_mapping = std::move(newMapping);
    g_leftCal = lc;
    g_rightCal = rc;
}

std::string enumerate_codes_json(int fd) {
    std::ostringstream out;
    out << "[";
    bool first = true;
    unsigned char keybits[96] = {0};
    if (ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(keybits)), keybits) >= 0) {
        for (int code = 0; code < 768; code++) {
            if ((keybits[code / 8] >> (code % 8)) & 1) {
                if (!first) out << ",";
                first = false;
                out << "{\"type\":\"KEY\",\"code\":" << code << ",\"name\":\"" << json_escape(key_name(code)) << "\"}";
            }
        }
    }
    unsigned char absbits[8] = {0};
    if (ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(absbits)), absbits) >= 0) {
        for (int code = 0; code < 64; code++) {
            if ((absbits[code / 8] >> (code % 8)) & 1) {
                if (!first) out << ",";
                first = false;
                out << "{\"type\":\"ABS\",\"code\":" << code << ",\"name\":\"" << json_escape(abs_name(code)) << "\"}";
            }
        }
    }
    out << "]";
    return out.str();
}

/** Opens (without grabbing) whichever /dev/input node matches the requested Joy-Con role. */
bool try_open_and_identify(int role, int &outFd, std::string &outName, std::map<int, AbsInfoCache> &outAbs,
                            int *outDeniedCount = nullptr, int *outIoctlDeniedCount = nullptr) {
    DIR *dir = opendir("/dev/input");
    if (!dir) {
        if (outDeniedCount && (errno == EACCES || errno == EPERM)) *outDeniedCount += 1;
        return false;
    }
    int wantProduct = (role == ROLE_LEFT) ? PRODUCT_JOYCON_L : PRODUCT_JOYCON_R;
    bool found = false;
    struct dirent *entry;
    while ((entry = readdir(dir)) != nullptr) {
        std::string fname = entry->d_name;
        if (fname.rfind("event", 0) != 0) continue;
        std::string path = "/dev/input/" + fname;
        int fd = open(path.c_str(), O_RDONLY | O_NONBLOCK);
        if (fd < 0) {
            if (outDeniedCount && (errno == EACCES || errno == EPERM)) *outDeniedCount += 1;
            continue;
        }

        struct input_id id{};
        if (ioctl(fd, EVIOCGID, &id) < 0) {
            if (outIoctlDeniedCount && (errno == EACCES || errno == EPERM)) *outIoctlDeniedCount += 1;
            close(fd);
            continue;
        }
        if (id.vendor != VENDOR_NINTENDO || id.product != wantProduct) {
            close(fd);
            continue;
        }

        // Each Joy-Con exposes two evdev nodes with the SAME vendor/product: the actual
        // button/stick device, and a separate motion-sensor (IMU) device with no EV_KEY bits at
        // all. Vendor/product alone can't tell them apart, and readdir() order isn't guaranteed,
        // so without this check the grab could silently land on the IMU node — EVIOCGRAB still
        // succeeds (it's a real device), but no button ever fires and the "stick" is just
        // accelerometer noise.
        unsigned char keybits[96] = {0};
        bool hasAnyKey = false;
        if (ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(keybits)), keybits) >= 0) {
            for (unsigned char b : keybits) {
                if (b != 0) { hasAnyKey = true; break; }
            }
        }
        if (!hasAnyKey) {
            close(fd);
            continue;
        }

        char nameBuf[256] = {0};
        if (ioctl(fd, EVIOCGNAME(sizeof(nameBuf) - 1), nameBuf) < 0) {
            strncpy(nameBuf, "Joy-Con", sizeof(nameBuf) - 1);
        }

        std::map<int, AbsInfoCache> absInfo;
        for (int code : {ABS_X, ABS_Y, ABS_RX, ABS_RY, ABS_HAT0X, ABS_HAT0Y}) {
            struct input_absinfo info{};
            if (ioctl(fd, EVIOCGABS(code), &info) >= 0) {
                absInfo[code] = {info.minimum, info.maximum, true};
            }
        }

        outFd = fd;
        outName = nameBuf;
        outAbs = absInfo;
        found = true;
        break;
    }
    closedir(dir);
    return found;
}

void emit(int type, int code, int value) {
    if (code < 0) return;                                    // e.g. no trigger axis on this profile
    if (g_capture_only.load() && type != EV_SYN) return;     // guided-setup capture lock
    std::lock_guard<std::mutex> lock(g_emit_mutex);
    if (g_uinput_fd < 0) return;
    struct input_event ev{};
    ev.type = type;
    ev.code = code;
    ev.value = value;
    ssize_t written = write(g_uinput_fd, &ev, sizeof(ev));
    (void) written;
}

void update_hat_x() {
    int v = g_dpad_right.load() ? 1 : (g_dpad_left.load() ? -1 : 0);
    emit(EV_ABS, ABS_HAT0X, v);
    emit(EV_SYN, SYN_REPORT, 0);
}

void update_hat_y() {
    int v = g_dpad_down.load() ? 1 : (g_dpad_up.load() ? -1 : 0);
    emit(EV_ABS, ABS_HAT0Y, v);
    emit(EV_SYN, SYN_REPORT, 0);
}

// Logs each raw code that has no mapping exactly once, so `logcat -s joyncon_native` shows which
// kernel codes this phone's Joy-Con driver really sends when the default mapping doesn't match.
void log_unmapped_once(int role, int rawType, int code) {
    static std::mutex m;
    static std::set<int> seen;
    int key = (role << 16) | (rawType << 12) | (code & 0xfff);
    std::lock_guard<std::mutex> lock(m);
    if (!seen.insert(key).second) return;
    LOGI("UNMAPPED %s %s code=%d (0x%x)", role == ROLE_LEFT ? "LEFT" : "RIGHT",
         rawType == 0 ? "KEY" : "ABS", code, code);
}

std::string find_output_for(int role, int rawType, int code) {
    std::lock_guard<std::mutex> lock(g_mapping_mutex);
    for (auto &e : g_mapping) {
        if (e.role == role && e.rawType == rawType && e.rawCode == code) return e.output;
    }
    return "";
}

void handle_key(int role, int code, int value) {
    if (value == 2) return; // ignore autorepeat
    std::string outName = find_output_for(role, 0, code);
    if (outName.empty() || outName == "UNMAPPED") { log_unmapped_once(role, 0, code); return; }
    OutputSpec spec;
    if (!output_spec_for(outName, spec)) return;
    bool pressed = value != 0;
    switch (spec.kind) {
        case OutKind::KEY:
            emit(EV_KEY, translate_key(std_code_for_output(spec.keyCode)), pressed ? 1 : 0);
            // Real pads send ZL/ZR as a button AND a full trigger axis; do both so every layout sees it.
            if (spec.keyCode == BTN_TL2) emit(EV_ABS, trigger_l_code(), pressed ? 255 : 0);
            if (spec.keyCode == BTN_TR2) emit(EV_ABS, trigger_r_code(), pressed ? 255 : 0);
            emit(EV_SYN, SYN_REPORT, 0);
            break;
        case OutKind::DPAD_UP: g_dpad_up = pressed; update_hat_y(); break;
        case OutKind::DPAD_DOWN: g_dpad_down = pressed; update_hat_y(); break;
        case OutKind::DPAD_LEFT: g_dpad_left = pressed; update_hat_x(); break;
        case OutKind::DPAD_RIGHT: g_dpad_right = pressed; update_hat_x(); break;
        case OutKind::TRIGGER_L_AXIS:
            emit(EV_ABS, trigger_l_code(), pressed ? 255 : 0);
            emit(EV_KEY, translate_key(BTN_TL2), pressed ? 1 : 0);
            emit(EV_SYN, SYN_REPORT, 0);
            break;
        case OutKind::TRIGGER_R_AXIS:
            emit(EV_ABS, trigger_r_code(), pressed ? 255 : 0);
            emit(EV_KEY, translate_key(BTN_TR2), pressed ? 1 : 0);
            emit(EV_SYN, SYN_REPORT, 0);
            break;
        default: break;
    }
}

void handle_abs(int role, int code, int value, DeviceCtx &ctx) {
    std::string outName = find_output_for(role, 1, code);
    if (outName.empty() || outName == "UNMAPPED") { log_unmapped_once(role, 1, code); return; }
    OutputSpec spec;
    if (!output_spec_for(outName, spec)) return;

    if (spec.kind == OutKind::DPAD_UP) { g_dpad_up = value < 0; update_hat_y(); return; }
    if (spec.kind == OutKind::DPAD_DOWN) { g_dpad_down = value > 0; update_hat_y(); return; }
    if (spec.kind == OutKind::DPAD_LEFT) { g_dpad_left = value < 0; update_hat_x(); return; }
    if (spec.kind == OutKind::DPAD_RIGHT) { g_dpad_right = value > 0; update_hat_x(); return; }

    int minIn = -32767, maxIn = 32767;
    auto it = ctx.absInfo.find(code);
    if (it != ctx.absInfo.end() && it->second.known) {
        minIn = it->second.minVal;
        maxIn = it->second.maxVal;
    }
    if (maxIn == minIn) return;

    double norm = (double) (value - minIn) / (double) (maxIn - minIn);
    double centered = norm * 2.0 - 1.0;

    StickCal cal;
    bool isX = (spec.kind == OutKind::STICK_LX || spec.kind == OutKind::STICK_RX);
    {
        std::lock_guard<std::mutex> lock(g_mapping_mutex);
        cal = (spec.kind == OutKind::STICK_LX || spec.kind == OutKind::STICK_LY) ? g_leftCal : g_rightCal;
    }
    if (isX && cal.invertX) centered = -centered;
    if (!isX && cal.invertY) centered = -centered;

    double dz = cal.deadzonePercent / 100.0;
    if (std::fabs(centered) < dz) {
        centered = 0.0;
    } else {
        double sign = centered < 0 ? -1.0 : 1.0;
        centered = sign * ((std::fabs(centered) - dz) / (1.0 - dz));
    }

    int outVal = (int) std::lround(centered * 32767.0);
    int outCode = (spec.kind == OutKind::STICK_LX) ? ABS_X
                : (spec.kind == OutKind::STICK_LY) ? ABS_Y
                : (spec.kind == OutKind::STICK_RX) ? stick_rx_code()
                : stick_ry_code();
    emit(EV_ABS, outCode, outVal);
    emit(EV_SYN, SYN_REPORT, 0);
}

void record_raw(int role, int type, int code, int dir) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    g_last_raw.seq++;
    g_last_raw.role = role;
    g_last_raw.type = type;
    g_last_raw.code = code;
    g_last_raw.dir = dir;
}

void track_abs_for_config(int role, int code, int value, DeviceCtx &ctx) {
    int minIn = -32767, maxIn = 32767;
    auto it = ctx.absInfo.find(code);
    if (it != ctx.absInfo.end() && it->second.known) { minIn = it->second.minVal; maxIn = it->second.maxVal; }
    if (maxIn == minIn) return;
    double c = ((double) (value - minIn) / (double) (maxIn - minIn)) * 2.0 - 1.0;
    auto armed = ctx.absArmed.find(code);
    bool isArmed = (armed == ctx.absArmed.end()) ? true : armed->second;
    if (std::fabs(c) < 0.3) { ctx.absArmed[code] = true; return; }
    if (std::fabs(c) > 0.6 && isArmed) {
        ctx.absArmed[code] = false;
        record_raw(role, 1, code, c > 0 ? 1 : -1);
    }
}

void reader_loop(DeviceCtx *ctx, int role) {
    while (ctx->running.load()) {
        int fd = ctx->fd.load();
        if (fd < 0) break;
        struct pollfd pfd{};
        pfd.fd = fd;
        pfd.events = POLLIN;
        int rc = poll(&pfd, 1, 200);
        if (rc < 0) {
            if (errno == EINTR) continue;
            break;
        }
        if (rc == 0) continue;
        if (pfd.revents & (POLLHUP | POLLERR | POLLNVAL)) break;
        if (pfd.revents & POLLIN) {
            struct input_event ev{};
            while (true) {
                ssize_t n = read(fd, &ev, sizeof(ev));
                if (n != (ssize_t) sizeof(ev)) break;
                if (ev.type == EV_KEY) {
                    if (ev.value == 1) record_raw(role, 0, ev.code, 1);
                    handle_key(role, ev.code, ev.value);
                } else if (ev.type == EV_ABS) {
                    track_abs_for_config(role, ev.code, ev.value, *ctx);
                    handle_abs(role, ev.code, ev.value, *ctx);
                }
            }
        }
    }
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        int fd = ctx->fd.load();
        if (fd >= 0) {
            if (ctx->grabbed.load()) ioctl(fd, EVIOCGRAB, 0);
            close(fd);
        }
        ctx->fd = -1;
        ctx->grabbed = false;
    }
    ctx->running = false;
}

void release_device(DeviceCtx &ctx) {
    ctx.running = false;
    if (ctx.th.joinable()) ctx.th.join();
    std::lock_guard<std::mutex> lock(g_state_mutex);
    int fd = ctx.fd.load();
    if (fd >= 0) {
        if (ctx.grabbed.load()) ioctl(fd, EVIOCGRAB, 0);
        close(fd);
    }
    ctx.fd = -1;
    ctx.grabbed = false;
}


// ---------------------------------------------------------------------------------------------
// IMU (gyro) passthrough
// ---------------------------------------------------------------------------------------------

bool test_bit(const unsigned char *bits, int bit) { return (bits[bit / 8] >> (bit % 8)) & 1; }

/** Opens (without grabbing) the motion-sensor node of the Joy-Con with this role. */
bool try_open_imu(int role, int &outFd, std::string &outName) {
    DIR *dir = opendir("/dev/input");
    if (!dir) return false;
    int wantProduct = (role == ROLE_LEFT) ? PRODUCT_JOYCON_L : PRODUCT_JOYCON_R;
    bool found = false;
    struct dirent *entry;
    while ((entry = readdir(dir)) != nullptr) {
        std::string fname = entry->d_name;
        if (fname.rfind("event", 0) != 0) continue;
        int fd = open(("/dev/input/" + fname).c_str(), O_RDONLY | O_NONBLOCK);
        if (fd < 0) continue;
        struct input_id id{};
        if (ioctl(fd, EVIOCGID, &id) < 0 || id.vendor != VENDOR_NINTENDO || id.product != wantProduct) { close(fd); continue; }
        unsigned char props[8] = {0};
        unsigned char absbits[8] = {0};
        ioctl(fd, EVIOCGPROP(sizeof(props)), props);
        ioctl(fd, EVIOCGBIT(EV_ABS, sizeof(absbits)), absbits);
        bool accel = test_bit(props, INPUT_PROP_ACCELEROMETER);
        bool hasGyro = test_bit(absbits, ABS_RX) && test_bit(absbits, ABS_RY) && test_bit(absbits, ABS_RZ);
        bool hasAccel = test_bit(absbits, ABS_X) && test_bit(absbits, ABS_Y) && test_bit(absbits, ABS_Z);
        if (!accel || !hasGyro || !hasAccel) { close(fd); continue; }
        char nameBuf[256] = {0};
        if (ioctl(fd, EVIOCGNAME(sizeof(nameBuf) - 1), nameBuf) < 0) strncpy(nameBuf, "Joy-Con IMU", sizeof(nameBuf) - 1);
        for (int i = 0; i < 6; i++) {
            memset(&g_imu_abs[i], 0, sizeof(g_imu_abs[i]));
            ioctl(fd, EVIOCGABS(IMU_AXES[i]), &g_imu_abs[i]);
        }
        outFd = fd;
        outName = nameBuf;
        found = true;
        break;
    }
    closedir(dir);
    return found;
}

void destroy_imu_uinput() {
    std::lock_guard<std::mutex> lock(g_imu_mutex);
    if (g_imu_uinput_fd >= 0) {
        ioctl(g_imu_uinput_fd, UI_DEV_DESTROY);
        close(g_imu_uinput_fd);
        LOGI("Destroyed virtual IMU");
    }
    g_imu_uinput_fd = -1;
}

/** Creates the virtual motion-sensor device that Android attaches to the virtual pad. */
bool create_imu_uinput() {
    if (!g_uinput_active.load()) return false;
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) { LOGE("IMU: open /dev/uinput failed: %s", strerror(errno)); return false; }
    ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_ACCELEROMETER);
    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    ioctl(fd, UI_SET_EVBIT, EV_MSC);
    ioctl(fd, UI_SET_MSCBIT, MSC_TIMESTAMP);
    for (int code : IMU_AXES) ioctl(fd, UI_SET_ABSBIT, code);
    ioctl(fd, UI_SET_PHYS, VIRTUAL_PHYS);

    struct uinput_setup usetup{};
    usetup.id = g_pad_id;
    std::string name = g_pad_name + " IMU";
    strncpy(usetup.name, name.c_str(), sizeof(usetup.name) - 1);
    if (ioctl(fd, UI_DEV_SETUP, &usetup) < 0) { LOGE("IMU: UI_DEV_SETUP failed: %s", strerror(errno)); close(fd); return false; }
    for (int i = 0; i < 6; i++) {
        struct uinput_abs_setup a{};
        a.code = IMU_AXES[i];
        a.absinfo = g_imu_abs[i]; // same range + resolution, so Android converts to m/s^2 and rad/s correctly
        if (a.absinfo.maximum == a.absinfo.minimum) { a.absinfo.minimum = -32767; a.absinfo.maximum = 32767; }
        ioctl(fd, UI_ABS_SETUP, &a);
    }
    if (ioctl(fd, UI_DEV_CREATE) < 0) { LOGE("IMU: UI_DEV_CREATE failed: %s", strerror(errno)); close(fd); return false; }
    {
        std::lock_guard<std::mutex> lock(g_imu_mutex);
        g_imu_uinput_fd = fd;
    }
    LOGI("Created virtual IMU '%s' (phys %s)", name.c_str(), VIRTUAL_PHYS);
    return true;
}

void imu_forward(const struct input_event &in) {
    if (g_capture_only.load() && in.type != EV_SYN) return;
    std::lock_guard<std::mutex> lock(g_imu_mutex);
    if (g_imu_uinput_fd < 0) return;
    struct input_event ev{};
    ev.type = in.type;
    ev.code = in.code;
    ev.value = in.value;
    ssize_t w = write(g_imu_uinput_fd, &ev, sizeof(ev));
    (void) w;
}

DeviceCtx g_imu;

// ---- Raw motion data of BOTH Joy-Cons, for the app's own 3D view / gyro console ----
// Filled by imu_reader_loop for the Joy-Con the merge has grabbed, and by the monitor thread (plain,
// non-exclusive reads) for the other one. Streamed to the app over 127.0.0.1:IMU_PORT.
constexpr int IMU_PORT = 47011;
struct ImuRaw {
    std::atomic<int> v[6];
    std::atomic<int> res[6];
    std::atomic<long> seq{0};
    std::atomic<bool> present{false};
};
ImuRaw g_imuRaw[2];
std::atomic<bool> g_imu_threads{false};

void imu_store(int role, const struct input_event &ev) {
    if (role < 0 || role > 1 || ev.type != EV_ABS) {
        if (role >= 0 && role <= 1 && ev.type == EV_SYN) g_imuRaw[role].seq++;
        return;
    }
    for (int i = 0; i < 6; i++) if (IMU_AXES[i] == ev.code) { g_imuRaw[role].v[i] = ev.value; break; }
}

void imu_store_res(int role, int fd) {
    for (int i = 0; i < 6; i++) {
        struct input_absinfo a{};
        if (ioctl(fd, EVIOCGABS(IMU_AXES[i]), &a) >= 0) g_imuRaw[role].res[i] = a.resolution;
    }
    g_imuRaw[role].present = true;
}

void imu_reader_loop(DeviceCtx *ctx) {
    while (ctx->running.load()) {
        int fd = ctx->fd.load();
        if (fd < 0) break;
        struct pollfd pfd{};
        pfd.fd = fd;
        pfd.events = POLLIN;
        int rc = poll(&pfd, 1, 200);
        if (rc < 0) { if (errno == EINTR) continue; break; }
        if (rc == 0) continue;
        if (pfd.revents & (POLLHUP | POLLERR | POLLNVAL)) break;
        struct input_event ev{};
        while (read(fd, &ev, sizeof(ev)) == (ssize_t) sizeof(ev)) {
            if (ev.type == EV_ABS || ev.type == EV_MSC || ev.type == EV_SYN) imu_forward(ev);
            imu_store(g_imu_role.load(), ev);
        }
    }
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        int fd = ctx->fd.load();
        if (fd >= 0) {
            if (ctx->grabbed.load()) ioctl(fd, EVIOCGRAB, 0);
            close(fd);
        }
        ctx->fd = -1;
        ctx->grabbed = false;
    }
    ctx->running = false;
    destroy_imu_uinput(); // the Joy-Con went away: its sensors go with it
}

void release_imu() {
    g_imu.running = false;
    if (g_imu.th.joinable()) g_imu.th.join();
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        int fd = g_imu.fd.load();
        if (fd >= 0) {
            if (g_imu.grabbed.load()) ioctl(fd, EVIOCGRAB, 0);
            close(fd);
        }
        g_imu.fd = -1;
        g_imu.grabbed = false;
    }
    destroy_imu_uinput();
    g_imu_role = -1;
}

/** One supervisor pass for the gyro: follow the chosen source, (re)open it, rebuild the virtual IMU. */
void supervise_imu() {
    int src = g_gyro_src.load();
    int wantRole = (src == G_LEFT) ? ROLE_LEFT : (src == G_RIGHT) ? ROLE_RIGHT : -1;
    if (g_imu.fd.load() >= 0 && g_imu_role.load() != wantRole) release_imu();
    if (wantRole < 0 || !g_uinput_active.load()) return;
    if (g_imu.fd.load() >= 0) {
        // The pad was rebuilt (profile change): rebuild the IMU with the new identity.
        bool missing;
        { std::lock_guard<std::mutex> lock(g_imu_mutex); missing = g_imu_uinput_fd < 0; }
        if (missing) create_imu_uinput();
        return;
    }
    int fd = -1;
    std::string name;
    if (!try_open_imu(wantRole, fd, name)) return;
    if (ioctl(fd, EVIOCGRAB, 1) < 0) {
        LOGE("IMU: EVIOCGRAB failed for %s: %s", name.c_str(), strerror(errno));
        close(fd);
        return;
    }
    if (g_imu.th.joinable()) g_imu.th.join();
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_imu.fd = fd;
        g_imu.grabbed = true;
        g_imu.name = name;
    }
    g_imu_role = wantRole;
    imu_store_res(wantRole, fd);
    create_imu_uinput();
    g_imu.running = true;
    g_imu.th = std::thread(imu_reader_loop, &g_imu);
    LOGI("Gyro source: %s", name.c_str());
}

/** Reads whichever Joy-Con IMU nodes the merge hasn't grabbed (plain reads, nothing exclusive). */
void imu_monitor_loop() {
    int fds[2] = {-1, -1};
    long lastScan = 0;
    while (g_imu_threads.load()) {
        long now = (long) std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
        if (now - lastScan > 1000) {
            lastScan = now;
            for (int role = 0; role < 2; role++) {
                if (fds[role] >= 0) continue;
                int fd = -1; std::string name;
                if (try_open_imu(role, fd, name)) { fds[role] = fd; imu_store_res(role, fd); LOGI("IMU monitor: %s", name.c_str()); }
            }
        }
        struct pollfd p[2];
        int n = 0, map[2];
        for (int role = 0; role < 2; role++) if (fds[role] >= 0) { p[n].fd = fds[role]; p[n].events = POLLIN; p[n].revents = 0; map[n] = role; n++; }
        if (n == 0) { usleep(200 * 1000); continue; }
        if (poll(p, n, 100) <= 0) continue;
        for (int i = 0; i < n; i++) {
            int role = map[i];
            if (p[i].revents & (POLLHUP | POLLERR | POLLNVAL)) { close(fds[role]); fds[role] = -1; g_imuRaw[role].present = false; continue; }
            if (!(p[i].revents & POLLIN)) continue;
            struct input_event ev{};
            while (read(fds[role], &ev, sizeof(ev)) == (ssize_t) sizeof(ev)) {
                if (g_imu_role.load() != role) imu_store(role, ev); // the grabbed one is stored by its reader
            }
        }
    }
    for (int fd : fds) if (fd >= 0) close(fd);
}

/** accel -> m/s^2, gyro -> rad/s, using the driver's resolution (units per g / per deg/s). */
void imu_si(int role, double out[6]) {
    for (int i = 0; i < 6; i++) {
        double raw = g_imuRaw[role].v[i].load();
        double res = g_imuRaw[role].res[i].load();
        if (i < 3) out[i] = res > 0 ? raw / res * 9.80665 : raw / 4096.0 * 9.80665;
        else out[i] = res > 0 ? raw / res * (M_PI / 180.0) : raw / 14.247 * (M_PI / 180.0) / 1000.0;
    }
}

/** 127.0.0.1 only: one line of JSON per ~10 ms to whoever connects (the app). */
void imu_server_loop() {
    signal(SIGPIPE, SIG_IGN);
    int srv = socket(AF_INET, SOCK_STREAM, 0);
    if (srv < 0) { LOGE("IMU stream: socket failed: %s", strerror(errno)); return; }
    int one = 1;
    setsockopt(srv, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));
    struct sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(IMU_PORT);
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (bind(srv, (struct sockaddr *) &addr, sizeof(addr)) < 0 || listen(srv, 2) < 0) {
        LOGE("IMU stream: bind/listen :%d failed: %s", IMU_PORT, strerror(errno));
        close(srv);
        return;
    }
    LOGI("IMU stream listening on 127.0.0.1:%d", IMU_PORT);
    while (g_imu_threads.load()) {
        struct pollfd pa{srv, POLLIN, 0};
        if (poll(&pa, 1, 500) <= 0) continue;
        int c = accept(srv, nullptr, nullptr);
        if (c < 0) continue;
        while (g_imu_threads.load()) {
            std::ostringstream o;
            o << std::fixed << std::setprecision(4) << "{";
            for (int role = 0; role < 2; role++) {
                double v[6]; imu_si(role, v);
                o << (role ? ",\"r\":" : "\"l\":") << "{\"ok\":" << (g_imuRaw[role].present.load() ? "true" : "false")
                  << ",\"seq\":" << g_imuRaw[role].seq.load() << ",\"grab\":" << (g_imu_role.load() == role ? "true" : "false") << ",\"v\":[";
                for (int i = 0; i < 6; i++) o << (i ? "," : "") << v[i];
                o << "],\"raw\":[";
                for (int i = 0; i < 6; i++) o << (i ? "," : "") << g_imuRaw[role].v[i].load();
                o << "]}";
            }
            o << "}\n";
            std::string line = o.str();
            if (send(c, line.data(), line.size(), MSG_NOSIGNAL) < 0) break;
            usleep(10 * 1000);
        }
        close(c);
    }
    close(srv);
}

void start_imu_threads() {
    if (g_imu_threads.exchange(true)) return;
    std::thread(imu_monitor_loop).detach();
    std::thread(imu_server_loop).detach();
}

const char *gyro_label(int src) { return src == G_OFF ? "OFF" : src == G_LEFT ? "LEFT" : "RIGHT"; }

// ---------------------------------------------------------------------------------------------
// NFC (right Joy-Con) over /dev/hidraw. Root only: hidraw nodes are not open to shell or apps.
// Protocol (dekuNukem's Nintendo_Switch_Reverse_Engineering notes, CTCaer's jc_toolkit):
//   subcmd 0x03 [0x31]  -> input reports become 0x31 (buttons + MCU data)
//   subcmd 0x22 [0x01]  -> MCU on; wait for MCU state "standby" (status report type 0x01, byte 0x01)
//   subcmd 0x21 [0x21 0x00 0x04 ...crc] -> MCU into NFC mode; wait for state 0x04
//   report 0x11 cmd 0x02 (NFC) sub 0x04 start-waiting, then sub 0x01 start-polling every ~300 ms
//   NFC state reports (type 0x2a) carry tag-present, tag IC and the UID.
// Afterwards: stop polling, MCU off, input mode back to 0x30 (what hid-nintendo expects).
// hidraw reads/writes include the report ID as byte 0, so every offset is +1 vs. the docs.
// ---------------------------------------------------------------------------------------------
namespace nfc {

uint8_t crc8(const uint8_t *d, size_t n) {
    uint8_t c = 0;
    for (size_t i = 0; i < n; i++) {
        c ^= d[i];
        for (int b = 0; b < 8; b++) c = (c & 0x80) ? (uint8_t) ((c << 1) ^ 0x07) : (uint8_t) (c << 1);
    }
    return c;
}

const uint8_t NEUTRAL_RUMBLE[8] = {0x00, 0x01, 0x40, 0x40, 0x00, 0x01, 0x40, 0x40};

struct Reader {
    int fd = -1;
    int counter = 0;
    std::vector<std::string> log;

    bool send(uint8_t reportId, uint8_t payload[48]) {
        uint8_t buf[49];
        buf[0] = reportId;
        payload[0] = (uint8_t) (counter++ & 0x0f);
        memcpy(payload + 1, NEUTRAL_RUMBLE, 8);
        memcpy(buf + 1, payload, 48);
        return write(fd, buf, sizeof(buf)) == (ssize_t) sizeof(buf);
    }
    bool subcmd(uint8_t id, std::initializer_list<uint8_t> args) {
        uint8_t p[48] = {0};
        p[9] = id;
        int i = 10;
        for (uint8_t a : args) p[i++] = a;
        return send(0x01, p);
    }
    bool mcuConfigNfc() {
        uint8_t p[48] = {0};
        p[9] = 0x21;           // set MCU config
        p[10] = 0x21;          // MCU command
        uint8_t arg[36] = {0};
        arg[0] = 0x00;
        arg[1] = 0x04;         // NFC mode
        memcpy(p + 11, arg, 36);
        p[47] = crc8(arg, 36);
        return send(0x01, p);
    }
    bool mcuStatus() {
        uint8_t p[48] = {0};
        p[9] = 0x01;
        return send(0x11, p);
    }
    bool mcuNfc(uint8_t sub, std::initializer_list<uint8_t> args) {
        uint8_t p[48] = {0};
        p[9] = 0x02;
        uint8_t arg[36] = {0};
        arg[0] = sub;
        int i = 1;
        for (uint8_t a : args) arg[i++] = a;
        memcpy(p + 10, arg, 36);
        p[46] = crc8(arg, 36);
        return send(0x11, p);
    }
    /** Reads one input report (with report ID at [0]); returns length or 0 on timeout. */
    int readReport(uint8_t *buf, int cap, int timeoutMs) {
        struct pollfd pfd{fd, POLLIN, 0};
        if (poll(&pfd, 1, timeoutMs) <= 0) return 0;
        ssize_t n = read(fd, buf, cap);
        return n > 0 ? (int) n : 0;
    }
    /** Keeps asking for MCU status until it reports [state] (0x01 standby, 0x04 NFC). */
    bool waitMcuState(uint8_t state, int timeoutMs) {
        auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
        uint8_t r[512];
        auto nextAsk = std::chrono::steady_clock::now();
        while (std::chrono::steady_clock::now() < end) {
            if (std::chrono::steady_clock::now() >= nextAsk) { mcuStatus(); nextAsk += std::chrono::milliseconds(60); }
            int n = readReport(r, sizeof(r), 20);
            if (n > 56 && r[0] == 0x31 && r[49] == 0x01 && r[56] == state) return true;
        }
        return false;
    }
};

bool find_hidraw(int product, std::string &outPath) {
    DIR *dir = opendir("/sys/class/hidraw");
    if (!dir) return false;
    struct dirent *e;
    bool found = false;
    while ((e = readdir(dir)) != nullptr) {
        std::string n = e->d_name;
        if (n.rfind("hidraw", 0) != 0) continue;
        std::ifstream f("/sys/class/hidraw/" + n + "/device/uevent");
        std::string line;
        while (std::getline(f, line)) {
            if (line.rfind("HID_ID=", 0) != 0) continue;
            unsigned bus = 0, vendor = 0, prod = 0;
            if (sscanf(line.c_str() + 7, "%x:%x:%x", &bus, &vendor, &prod) == 3 &&
                vendor == (unsigned) VENDOR_NINTENDO && prod == (unsigned) product) {
                outPath = "/dev/" + n;
                found = true;
            }
        }
        if (found) break;
    }
    closedir(dir);
    return found;
}

std::string hex(const uint8_t *d, int n, char sep) {
    std::ostringstream o;
    for (int i = 0; i < n; i++) {
        if (i && sep) o << sep;
        o << std::uppercase << std::hex << std::setw(2) << std::setfill('0') << (int) d[i];
    }
    return o.str();
}

/**
 * Reads the whole NTAG215 (540 bytes = an amiibo) on the tag that was just detected. The MCU sends it
 * in two 0x3a "NFC data" reports: fragment 1 carries bytes 0-244 at report offset 116, fragment 2
 * bytes 245-539 at offset 56 (hidraw offsets, report ID included). Then the IC reports "read finished".
 */
bool read_ntag215(Reader &rd, uint8_t out[540], std::string &err) {
    rd.mcuNfc(0x04, {0x00, 0x00, 0x08, 0x00});
    usleep(50 * 1000);
    // 0x06 = read NTAG: last packet, 19-byte payload, 0xd0, UID length 7 + any UID, all NTAG types,
    // 3 page ranges: 0x00-0x3b, 0x3c-0x77, 0x78-0x86 (135 pages).
    rd.mcuNfc(0x06, {0x00, 0x00, 0x08, 0x13, 0xd0, 0x07, 0, 0, 0, 0, 0, 0, 0, 0x00, 0x03,
                     0x00, 0x3b, 0x3c, 0x77, 0x78, 0x86, 0x00, 0x00});
    bool got1 = false, got2 = false;
    auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(4000);
    auto nextKeep = std::chrono::steady_clock::now();
    uint8_t r[512];
    while (std::chrono::steady_clock::now() < end) {
        if (std::chrono::steady_clock::now() >= nextKeep) {
            rd.mcuNfc(0x04, {0x00, 0x00, 0x08, 0x00}); // keep-alive so the MCU keeps sending fragments
            nextKeep += std::chrono::milliseconds(100);
        }
        int n = rd.readReport(r, sizeof(r), 20);
        if (n < 57 || r[0] != 0x31) continue;
        if (r[49] == 0x3a && r[52] == 0x01 && n >= 116 + 245) { memcpy(out, r + 116, 245); got1 = true; }
        else if (r[49] == 0x3a && r[52] == 0x02 && n >= 56 + 295) { memcpy(out + 245, r + 56, 295); got2 = true; }
        else if (r[49] == 0x2a && r[56] == 0x04 && got1 && got2) return true; // read finished
        else if (r[49] == 0x2a && r[56] == 0x07) { err = "NFC read error 0x" + hex(&r[50], 1, 0); return false; }
    }
    if (got1 && got2) return true; // data is complete even if "finished" was missed
    err = std::string("Tag read timed out (") + (got1 ? "got part 1, " : "") + (got2 ? "got part 2, " : "") + "keep the tag still on the stick)";
    return false;
}

std::string scan(int timeoutMs, bool readData) {
    Reader rd;
    std::string path, uid, err;
    int tagIc = -1;
    std::string dataHex;
    auto result = [&](bool ok) {
        std::ostringstream o;
        o << "{\"ok\":" << (ok ? "true" : "false") << ",\"uid\":\"" << uid << "\",\"tagIc\":" << tagIc
          << ",\"data\":\"" << dataHex << "\""
          << ",\"hidraw\":\"" << json_escape(path) << "\",\"error\":\"" << json_escape(err) << "\",\"log\":[";
        for (size_t i = 0; i < rd.log.size(); i++) o << (i ? "," : "") << "\"" << json_escape(rd.log[i]) << "\"";
        o << "]}";
        return o.str();
    };
    if (!find_hidraw(PRODUCT_JOYCON_R, path)) { err = "Right Joy-Con not found in /sys/class/hidraw (is it connected?)"; return result(false); }
    rd.fd = open(path.c_str(), O_RDWR | O_NONBLOCK);
    if (rd.fd < 0) {
        err = "open " + path + " failed: " + strerror(errno) + (errno == EACCES ? " (NFC needs root; Shizuku/shell can't open hidraw)" : "");
        return result(false);
    }
    rd.log.push_back("opened " + path);
    bool ok = false;
    do {
        rd.subcmd(0x03, {0x31}); usleep(100 * 1000);
        rd.subcmd(0x22, {0x00}); usleep(50 * 1000);
        rd.subcmd(0x22, {0x01});
        if (!rd.waitMcuState(0x01, 3000)) { err = "MCU didn't reach standby (no 0x31 reports)"; break; }
        rd.log.push_back("MCU standby");
        rd.mcuConfigNfc();
        if (!rd.waitMcuState(0x04, 3000)) { err = "MCU didn't switch to NFC mode"; break; }
        rd.log.push_back("MCU in NFC mode; hold a tag on the right stick");
        rd.mcuNfc(0x04, {0x00, 0x00, 0x08, 0x00});
        auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
        auto nextPoll = std::chrono::steady_clock::now();
        uint8_t r[512];
        while (!ok && std::chrono::steady_clock::now() < end) {
            if (std::chrono::steady_clock::now() >= nextPoll) {
                rd.mcuNfc(0x01, {0x00, 0x00, 0x08, 0x05, 0x00, 0xff, 0xff, 0x00, 0x01});
                nextPoll += std::chrono::milliseconds(300);
            }
            int n = rd.readReport(r, sizeof(r), 30);
            if (n < 66 || r[0] != 0x31 || r[49] != 0x2a) continue;
            if (r[50] != 0 && err.empty()) err = "NFC error 0x" + hex(&r[50], 1, 0);
            if (r[60] == 1) {
                int len = r[64];
                if (len <= 0 || len > 10 || 65 + len > n) continue;
                uid = hex(&r[65], len, ':');
                tagIc = r[62];
                err.clear();
                ok = true;
            }
        }
        if (!ok && err.empty()) err = "No tag seen within " + std::to_string(timeoutMs / 1000) + " s";
        if (ok && readData) {
            uint8_t ntag[540] = {0};
            std::string readErr;
            if (read_ntag215(rd, ntag, readErr)) {
                dataHex = hex(ntag, 540, 0);
                rd.log.push_back("read 540 bytes (NTAG215)");
            } else {
                err = readErr; // tag ID is still reported
                rd.log.push_back("full read failed: " + readErr);
            }
        }
    } while (false);
    // Always put the Joy-Con back the way hid-nintendo left it.
    rd.mcuNfc(0x02, {0x00, 0x00, 0x08, 0x00}); usleep(50 * 1000);
    rd.subcmd(0x22, {0x00}); usleep(50 * 1000);
    rd.subcmd(0x03, {0x30});
    rd.log.push_back("restored input mode 0x30, MCU off");
    close(rd.fd);
    if (ok) rd.log.push_back("tag " + uid);
    return result(ok);
}

} // namespace nfc

bool create_uinput_device() {
    const int profile = g_want_profile.load();
    const bool fallback = g_ps5_fallback.load();
    // Codes below are computed from g_cur_*, so publish the target profile first.
    g_cur_profile = profile;
    g_cur_fallback = fallback;
    const Layout layout = layout_for(profile, fallback);

    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_last_error = std::string("open /dev/uinput failed: ") + strerror(errno);
        LOGE("%s", g_last_error.c_str());
        return false;
    }

    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    for (auto &kv : output_table()) {
        if (kv.second.kind == OutKind::KEY) ioctl(fd, UI_SET_KEYBIT, translate_key(std_code_for_output(kv.second.keyCode)));
    }
    // Trigger buttons are always sent alongside the trigger axes.
    ioctl(fd, UI_SET_KEYBIT, translate_key(BTN_TL2));
    ioctl(fd, UI_SET_KEYBIT, translate_key(BTN_TR2));

    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    const int rsX = stick_rx_code(), rsY = stick_ry_code(), trL = trigger_l_code(), trR = trigger_r_code();
    for (int code : {ABS_X, ABS_Y, rsX, rsY, trL, trR, ABS_HAT0X, ABS_HAT0Y}) {
        if (code >= 0) ioctl(fd, UI_SET_ABSBIT, code);
    }

    struct uinput_setup usetup{};
    const char *name = "JoynCon Virtual Gamepad";
    switch (profile) {
        case P_XBOX:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x045e; usetup.id.product = 0x028e; usetup.id.version = 0x0114;
            name = "Microsoft X-Box 360 pad";
            break;
        case P_XBOXONE:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x045e; usetup.id.product = 0x02ea; usetup.id.version = 0x0301;
            name = "Microsoft X-Box One S pad";
            break;
        case P_DINPUT:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x046d; usetup.id.product = 0xc216; usetup.id.version = 0x0110;
            name = "Logitech Logitech Dual Action";
            break;
        case P_PS4:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x054c; usetup.id.product = 0x09cc; usetup.id.version = 0x8111;
            name = "Sony Interactive Entertainment Wireless Controller";
            break;
        case P_PS5:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x054c; usetup.id.product = 0x0ce6; usetup.id.version = 0x8111;
            name = "Sony Interactive Entertainment DualSense Wireless Controller";
            break;
        case P_SWITCHPRO:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x057e; usetup.id.product = 0x2009; usetup.id.version = 0x8111;
            name = "Nintendo Switch Pro Controller";
            break;
        case P_WIIU:
            usetup.id.bustype = BUS_BLUETOOTH; usetup.id.vendor = 0x057e; usetup.id.product = 0x0330; usetup.id.version = 0x8600;
            name = "Nintendo Wii Remote Pro Controller";
            break;
        case P_DS3:
            usetup.id.bustype = BUS_USB; usetup.id.vendor = 0x054c; usetup.id.product = 0x0268; usetup.id.version = 0x8111;
            name = "Sony PLAYSTATION(R)3 Controller";
            break;
        default:
            usetup.id.bustype = BUS_VIRTUAL; usetup.id.vendor = 0x0ee2; usetup.id.product = 0x0001; usetup.id.version = 1;
            break;
    }
    strncpy(usetup.name, name, sizeof(usetup.name) - 1);
    ioctl(fd, UI_SET_PHYS, VIRTUAL_PHYS);
    g_pad_id = usetup.id;
    g_pad_name = name;
    if (ioctl(fd, UI_DEV_SETUP, &usetup) < 0) {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_last_error = std::string("UI_DEV_SETUP failed: ") + strerror(errno);
        LOGE("%s", g_last_error.c_str());
        close(fd);
        return false;
    }

    auto setup_abs = [&](int code, int minV, int maxV, int flat) {
        struct uinput_abs_setup asetup{};
        asetup.code = code;
        asetup.absinfo.minimum = minV;
        asetup.absinfo.maximum = maxV;
        asetup.absinfo.flat = flat;
        asetup.absinfo.fuzz = 0;
        ioctl(fd, UI_ABS_SETUP, &asetup);
    };
    setup_abs(ABS_X, -32767, 32767, 1000);
    setup_abs(ABS_Y, -32767, 32767, 1000);
    setup_abs(rsX, -32767, 32767, 1000);
    setup_abs(rsY, -32767, 32767, 1000);
    // min == 0 makes Android read the triggers as one-directional (0.0-1.0) axes.
    if (trL >= 0) setup_abs(trL, 0, 255, 0);
    if (trR >= 0) setup_abs(trR, 0, 255, 0);
    setup_abs(ABS_HAT0X, -1, 1, 0);
    setup_abs(ABS_HAT0Y, -1, 1, 0);

    if (ioctl(fd, UI_DEV_CREATE) < 0) {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_last_error = std::string("UI_DEV_CREATE failed: ") + strerror(errno);
        LOGE("%s", g_last_error.c_str());
        close(fd);
        return false;
    }

    {
        std::lock_guard<std::mutex> lock(g_emit_mutex);
        g_uinput_fd = fd;
    }
    g_uinput_active = true;
    LOGI("Created virtual gamepad '%s' profile=%s layout=%d uid=%d", name, profile_label(profile), (int) layout, (int) getuid());
    return true;
}

void destroy_uinput_device() {
    destroy_imu_uinput(); // its identity belongs to this pad
    std::lock_guard<std::mutex> lock(g_emit_mutex);
    if (g_uinput_fd >= 0) {
        ioctl(g_uinput_fd, UI_DEV_DESTROY);
        close(g_uinput_fd);
    }
    g_uinput_fd = -1;
    g_uinput_active = false;
}

void supervisor_loop() {
    while (g_supervisor_running.load()) {
        for (int role = 0; role < 2; role++) {
            DeviceCtx &ctx = (role == ROLE_LEFT) ? g_left : g_right;
            bool needScan;
            {
                std::lock_guard<std::mutex> lock(g_state_mutex);
                needScan = ctx.fd.load() < 0;
            }
            if (!needScan) continue;

            int fd = -1;
            std::string name;
            std::map<int, AbsInfoCache> absInfo;
            int deniedCount = 0;
            int ioctlDeniedCount = 0;
            if (!try_open_and_identify(role, fd, name, absInfo, &deniedCount, &ioctlDeniedCount)) {
                if (deniedCount > 0) {
                    std::lock_guard<std::mutex> lock(g_state_mutex);
                    g_last_error = "Permission denied opening /dev/input/eventX as shell — "
                                   "SELinux policy likely blocks this device; see README";
                } else if (ioctlDeniedCount > 0) {
                    std::lock_guard<std::mutex> lock(g_state_mutex);
                    g_last_error = "shell can open /dev/input nodes but EVIOCGID is denied by SELinux's "
                                   "ioctl allowlist for this device type — see README";
                }
                continue;
            }

            if (ioctl(fd, EVIOCGRAB, 1) < 0) {
                std::string err = "EVIOCGRAB failed for " + name + ": " + strerror(errno);
                LOGE("%s", err.c_str());
                {
                    std::lock_guard<std::mutex> lock(g_state_mutex);
                    g_last_error = err;
                }
                close(fd);
                continue;
            }
            std::string codesJson = enumerate_codes_json(fd);
            {
                std::lock_guard<std::mutex> lock(g_state_mutex);
                ctx.fd = fd;
                ctx.grabbed = true;
                ctx.name = name;
                ctx.absInfo = absInfo;
                ctx.rawCodesJson = codesJson;
                g_last_error.clear(); // an old "not found / denied" message no longer applies
            }
            if (ctx.th.joinable()) ctx.th.join();
            ctx.running = true;
            ctx.th = std::thread(reader_loop, &ctx, role);
            LOGI("Grabbed role %d (%s)", role, name.c_str());
        }
        supervise_imu();
        for (int i = 0; i < 10 && g_supervisor_running.load(); i++) usleep(100 * 1000);
    }
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeScanRawDevices(JNIEnv *env, jobject) {
    std::ostringstream out;
    out << "{";
    bool first = true;
    for (int role = 0; role < 2; role++) {
        int fd = -1;
        std::string name;
        std::map<int, AbsInfoCache> absInfo;
        if (!try_open_and_identify(role, fd, name, absInfo)) continue;
        std::string codes = enumerate_codes_json(fd);
        close(fd);
        if (!first) out << ",";
        first = false;
        out << "\"" << (role == ROLE_LEFT ? "left" : "right") << "\":{";
        out << "\"name\":\"" << json_escape(name) << "\",";
        out << "\"codes\":" << codes;
        out << "}";
    }
    out << "}";
    return env->NewStringUTF(out.str().c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeStartMerge(JNIEnv *env, jobject, jstring mappingJson) {
    const char *chars = env->GetStringUTFChars(mappingJson, nullptr);
    parse_mapping(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(mappingJson, chars);

    if (g_uinput_fd >= 0 && (g_cur_profile.load() != g_want_profile.load() || g_cur_fallback.load() != g_ps5_fallback.load())) destroy_uinput_device();
    if (g_uinput_fd < 0) {
        if (!create_uinput_device()) return JNI_FALSE;
    }
    if (!g_supervisor_running.exchange(true)) {
        g_supervisor_thread = std::thread(supervisor_loop);
    }
    start_imu_threads();
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeUpdateMapping(JNIEnv *env, jobject, jstring mappingJson) {
    const char *chars = env->GetStringUTFChars(mappingJson, nullptr);
    parse_mapping(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(mappingJson, chars);
    // Axis layout switched while running: rebuild the virtual gamepad with the new axes.
    if (g_uinput_fd >= 0 && (g_cur_profile.load() != g_want_profile.load() || g_cur_fallback.load() != g_ps5_fallback.load())) {
        destroy_uinput_device();
        create_uinput_device();
    }
}

JNIEXPORT void JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeStopMerge(JNIEnv *, jobject) {
    g_supervisor_running = false;
    if (g_supervisor_thread.joinable()) g_supervisor_thread.join();
    release_device(g_left);
    release_device(g_right);
    release_imu();
    destroy_uinput_device();
    g_dpad_up = g_dpad_down = g_dpad_left = g_dpad_right = false;
}

JNIEXPORT void JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeSetCaptureOnly(JNIEnv *, jobject, jboolean on) {
    if (on == JNI_TRUE && !g_capture_only.load()) {
        // Release anything held down before going quiet, so no button stays "pressed" while locked.
        std::lock_guard<std::mutex> lock(g_emit_mutex);
        if (g_uinput_fd >= 0) {
            for (auto &kv : output_table()) {
                if (kv.second.kind != OutKind::KEY) continue;
                struct input_event ev{};
                ev.type = EV_KEY; ev.code = translate_key(std_code_for_output(kv.second.keyCode)); ev.value = 0;
                ssize_t w = write(g_uinput_fd, &ev, sizeof(ev)); (void) w;
            }
            struct input_event syn{};
            syn.type = EV_SYN; syn.code = SYN_REPORT;
            ssize_t w = write(g_uinput_fd, &syn, sizeof(syn)); (void) w;
        }
    }
    g_capture_only = (on == JNI_TRUE);
    LOGI("capture lock %s", on == JNI_TRUE ? "ON" : "OFF");
}

JNIEXPORT jboolean JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeIsUinputWritable(JNIEnv *, jobject) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) return JNI_FALSE;
    close(fd);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeIsEvdevReadable(JNIEnv *, jobject) {
    DIR *dir = opendir("/dev/input");
    if (!dir) return JNI_FALSE;
    bool any = false;
    struct dirent *entry;
    while ((entry = readdir(dir)) != nullptr) {
        std::string fname = entry->d_name;
        if (fname.rfind("event", 0) != 0) continue;
        int fd = open(("/dev/input/" + fname).c_str(), O_RDONLY | O_NONBLOCK);
        if (fd >= 0) {
            any = true;
            close(fd);
            break;
        }
    }
    closedir(dir);
    return any ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_eastonseidel_joyncon_shizuku_NfcNative_scan(JNIEnv *env, jobject, jint timeoutMs, jboolean readData) {
    std::string r = nfc::scan(timeoutMs < 1000 ? 1000 : (int) timeoutMs, readData == JNI_TRUE);
    return env->NewStringUTF(r.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_eastonseidel_joyncon_shizuku_UInputBridgeService_nativeGetStatusJson(JNIEnv *env, jobject) {
    std::ostringstream out;
    out << "{";
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        out << "\"left\":{\"grabbed\":" << (g_left.grabbed.load() ? "true" : "false")
            << ",\"name\":\"" << json_escape(g_left.name) << "\""
            << ",\"rawCodes\":" << (g_left.rawCodesJson.empty() ? "[]" : g_left.rawCodesJson) << "},";
        out << "\"right\":{\"grabbed\":" << (g_right.grabbed.load() ? "true" : "false")
            << ",\"name\":\"" << json_escape(g_right.name) << "\""
            << ",\"rawCodes\":" << (g_right.rawCodesJson.empty() ? "[]" : g_right.rawCodesJson) << "},";
        out << "\"uinputActive\":" << (g_uinput_active.load() ? "true" : "false") << ",";
        out << "\"detail\":\"" << json_escape(g_last_error) << "\",";
        out << "\"profile\":\"" << profile_label(g_cur_profile.load()) << "\",";
        {
            char pid[32];
            snprintf(pid, sizeof(pid), "%04x:%04x:%04x", g_pad_id.vendor, g_pad_id.product, g_pad_id.version);
            out << "\"padId\":\"" << pid << "\",";
        }
        out << "\"captureLock\":" << (g_capture_only.load() ? "true" : "false") << ",";
        out << "\"ps5Fallback\":" << (g_cur_fallback.load() ? "true" : "false") << ",";
        bool imuVirtual;
        { std::lock_guard<std::mutex> il(g_imu_mutex); imuVirtual = g_imu_uinput_fd >= 0; }
        out << "\"imu\":{\"grabbed\":" << (g_imu.grabbed.load() ? "true" : "false")
            << ",\"name\":\"" << json_escape(g_imu.name) << "\""
            << ",\"source\":\"" << gyro_label(g_gyro_src.load()) << "\""
            << ",\"virtual\":" << (imuVirtual ? "true" : "false") << "},";
        // Keep lastRaw LAST: RootMain strips it to decide whether the rest of the status changed.
        out << "\"lastRaw\":{\"seq\":" << g_last_raw.seq
            << ",\"role\":\"" << (g_last_raw.role == ROLE_RIGHT ? "RIGHT" : "LEFT") << "\""
            << ",\"type\":\"" << (g_last_raw.type == 1 ? "ABS" : "KEY") << "\""
            << ",\"code\":" << g_last_raw.code
            << ",\"dir\":" << g_last_raw.dir << "}";
    }
    out << "}";
    return env->NewStringUTF(out.str().c_str());
}

} // extern "C"
