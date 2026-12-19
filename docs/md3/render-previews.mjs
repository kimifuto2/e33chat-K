// Render docs/md3/*.html to PNG with Microsoft Edge (headless).
import { execFileSync } from "node:child_process";
import path from "node:path";
import { fileURLToPath } from "node:url";
const dir = path.dirname(fileURLToPath(import.meta.url));
const edge = process.env.EDGE_PATH || "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe";
const jobs = [["01-chat-light",1440,900],["02-chat-dark",1440,900],["03-settings-light",1440,900],["04-system",1600,1100],["05-adaptive",1600,940],["06-chat-light-original",1440,900],["07-settings-original",1440,900],["08-group-dialog-original",1440,900],["09-hud-original",1440,900]];
for (const [name,w,h] of jobs) {
  const out = path.join(dir, name + ".png");
  const url = "file:///" + path.join(dir, name + ".html").replace(/\\/g, "/");
  console.log("render", name);
  execFileSync(edge, ["--headless=new","--disable-gpu","--hide-scrollbars","--force-device-scale-factor=1",`--window-size=${w},${h}`,"--default-background-color=00000000",`--screenshot=${out}`,url], { stdio: "ignore", timeout: 60000 });
  console.log("  ->", out);
}
