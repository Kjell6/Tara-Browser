/**
 * The suggestions a page gives with a text field (`<datalist>`), as a list at
 * the field. The engine itself only hands them to the phone's password manager,
 * and most of those show nothing.
 */
const ROW = 48;
const ROWS = 4;
const GAP = 4;
const NOT_TYPED = ["color", "date", "datetime-local", "month", "range", "time", "week"];

export class Suggestions {
  constructor(window) {
    this.window = window;
    this.input = null;
    this.box = null;
    this.follow = () => this.place();
  }

  handleEvent({ type, composedTarget: target }) {
    if (type === "focusout" || type === "pagehide") {
      this.close();
    } else if (type === "input" && target === this.picking) {
      return;
    } else if (type === "input" || type === "click") {
      this.show(target);
    }
  }

  matches(input) {
    const typed = input.value.trim().toLowerCase();
    return Array.from(input.list.options).filter(
      ({ value, label, disabled }) =>
        value &&
        !disabled &&
        value !== input.value &&
        (value.toLowerCase().includes(typed) || label.toLowerCase().includes(typed))
    );
  }

  show(input) {
    this.close();
    const { document } = this.window;
    if (
      !this.window.HTMLInputElement.isInstance(input) ||
      !input.list ||
      input.readOnly ||
      input.disabled ||
      NOT_TYPED.includes(input.type)
    ) {
      return;
    }
    const options = this.matches(input);
    if (!options.length) {
      return;
    }
    const dark =
      this.window.matchMedia("(prefers-color-scheme: dark)").matches &&
      this.window.getComputedStyle(input).colorScheme.includes("dark");
    const box = document.createElement("div");
    // Above everything on the page, its own dialogs included.
    box.popover = "manual";
    this.style(box, {
      position: "fixed",
      margin: "0",
      padding: "0",
      border: "0",
      "box-sizing": "border-box",
      "border-radius": "8px",
      "box-shadow": "0 2px 10px rgba(0, 0, 0, 0.35)",
      background: dark ? "#2b2b2f" : "#fff",
      color: dark ? "#fff" : "#1b1b1f",
      font: "16px sans-serif",
      "text-align": "start",
      overflow: "hidden auto",
      "overscroll-behavior": "contain",
    });
    const root = box.attachShadow({ mode: "closed" });
    for (const { value, label } of options) {
      const row = document.createElement("div");
      this.style(row, {
        "min-height": `${ROW}px`,
        padding: "6px 12px",
        "box-sizing": "border-box",
        display: "flex",
        "flex-direction": "column",
        "justify-content": "center",
        "overflow-wrap": "anywhere",
        cursor: "pointer",
      });
      row.textContent = value;
      if (label && label !== value) {
        const second = document.createElement("div");
        this.style(second, { "font-size": "13px", opacity: "0.7" });
        second.textContent = label;
        row.append(second);
      }
      row.addEventListener("click", event => {
        event.stopPropagation();
        this.pick(input, value);
      });
      root.append(row);
    }
    // The field stays the one being written in.
    box.addEventListener("mousedown", event => event.preventDefault());
    (input.closest("dialog") || document.documentElement).append(box);
    this.input = input;
    this.box = box;
    box.showPopover();
    this.place();
    this.window.addEventListener("scroll", this.follow, { capture: true, passive: true });
    this.window.addEventListener("resize", this.follow);
  }

  style(element, rules) {
    for (const [name, value] of Object.entries(rules)) {
      element.style.setProperty(name, value, "important");
    }
  }

  place() {
    if (!this.box) {
      return;
    }
    const field = this.input.getBoundingClientRect();
    const height = this.window.innerHeight;
    if (!this.input.isConnected || field.bottom < 0 || field.top > height) {
      this.close();
      return;
    }
    const below = height - field.bottom - GAP;
    const above = field.top - GAP;
    const wanted = Math.min(this.box.scrollHeight, ROW * ROWS);
    const under = below >= wanted || below >= above;
    this.style(this.box, {
      left: `${field.left}px`,
      width: `${Math.max(field.width, 160)}px`,
      "max-height": `${Math.min(under ? below : above, ROW * ROWS)}px`,
      top: under ? `${field.bottom}px` : "auto",
      bottom: under ? "auto" : `${height - field.top}px`,
    });
  }

  pick(input, value) {
    this.close();
    this.picking = input;
    // As if it had been typed: the page hears of it.
    input.setUserInput(value);
    this.picking = null;
  }

  close() {
    if (!this.box) {
      return;
    }
    this.window.removeEventListener("scroll", this.follow, { capture: true });
    this.window.removeEventListener("resize", this.follow);
    this.box.remove();
    this.box = null;
    this.input = null;
  }
}
