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
        out << "\"captureLock\":" << (g_capture_only.load() ? "true" : "false") << ",";
        out << "\"ps5Fallback\":" << (g_cur_fallback.load() ? "true" : "false") << ",";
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
