import { createRoot } from "react-dom/client";
import { App } from "./App";
import { HABIT_ICONS } from "./look";
import "./styles.css";

/** Icons the screens use besides the habit icons. */
const UI_ICONS = [
  "add", "archive", "arrow_back", "calendar_month", "check", "chevron_left", "chevron_right", "close", "cloud_done",
  "cloud_off", "delete", "edit", "emoji_events", "expand_more", "favorite", "local_fire_department", "logout", "remove",
  "settings", "sync", "unarchive", "wb_twilight", "insights", "percent", "tag",
];

// Material Symbols Rounded, cut down to the glyphs Dayrise draws (the full font is several megabytes). Google wants
// the names sorted.
const glyphs = [...new Set([...Object.values(HABIT_ICONS), ...UI_ICONS])].sort();
const link = document.createElement("link");
link.rel = "stylesheet";
link.href =
  "https://fonts.googleapis.com/css2?family=Material+Symbols+Rounded:opsz,wght,FILL,GRAD@24,500,0..1,0" +
  `&icon_names=${glyphs.join(",")}&display=block`;
document.head.appendChild(link);

createRoot(document.getElementById("root")!).render(<App />);
