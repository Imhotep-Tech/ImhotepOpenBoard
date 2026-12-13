// The hero window rises into place as the page starts to scroll.
const shot = document.querySelector(".hero-shot");
const lift = () => shot.style.setProperty("--lift", `${Math.max(0, 40 - scrollY / 6)}px`);
addEventListener("scroll", lift, { passive: true });
requestAnimationFrame(() => shot.style.setProperty("--lift", "18px"));

// Rows, cards and lists come in as you reach them.
const targets = document.querySelectorAll(".row-media, .row-copy, .card, .fork-card, .themes-copy, .themes-stage, .rest-grid > div, .bench-grid > div, .dev-in, .faq-list dt, .steps li, .checks li, .facts > div");
targets.forEach((el, i) => {
  el.classList.add("rv");
  el.style.transitionDelay = `${(i % 4) * 60}ms`;
});
const seen = new IntersectionObserver((entries) => {
  for (const e of entries) if (e.isIntersecting) { e.target.classList.add("is-in"); seen.unobserve(e.target); }
}, { threshold: 0.12 });
targets.forEach((el) => seen.observe(el));
