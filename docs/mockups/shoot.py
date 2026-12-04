# Renders the design previews in docs/screenshots from app.html (needs: pip install playwright; playwright install chromium)
# Usage: python docs/mockups/shoot.py docs/screenshots
import sys
from pathlib import Path
from playwright.sync_api import sync_playwright

page_file = Path(__file__).with_name("app.html").resolve().as_uri()
out = Path(sys.argv[1] if len(sys.argv) > 1 else "docs/screenshots")
out.mkdir(parents=True, exist_ok=True)
shots = [("home", False), ("home", True), ("menu", False), ("engine", False),
         ("keepalive", False), ("test", False), ("diag", False), ("about", False)]

with sync_playwright() as p:
    browser = p.chromium.launch()
    page = browser.new_page(viewport={"width": 412, "height": 915}, device_scale_factor=2)
    for screen, light in shots:
        page.goto(f"{page_file}?s={screen}" + ("&light=1" if light else ""))
        page.wait_for_timeout(200)
        name = screen + ("-light" if light else "")
        page.locator(".phone").screenshot(path=str(out / f"{name}.png"))
        print(name)
    browser.close()
