(() => {
  const year = document.getElementById("year");
  if (year) year.textContent = String(new Date().getFullYear());

  document.querySelectorAll("[data-copy]").forEach((button) => {
    const original = button.textContent.trim();

    const done = () => {
      button.textContent = "Скопировано";
      window.setTimeout(() => {
        button.textContent = original;
      }, 1600);
    };

    const fallback = (value) => {
      const area = document.createElement("textarea");
      area.value = value;
      area.setAttribute("readonly", "");
      area.style.position = "fixed";
      area.style.opacity = "0";
      document.body.appendChild(area);
      area.select();
      try {
        document.execCommand("copy");
        done();
      } finally {
        area.remove();
      }
    };

    button.addEventListener("click", async () => {
      const value = button.getAttribute("data-copy") || "";
      try {
        await navigator.clipboard.writeText(value);
        done();
      } catch {
        fallback(value);
      }
    });
  });
})();
