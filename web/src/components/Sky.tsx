import { useEffect, useRef } from "react";
import { skyAt } from "../look";

/**
 * The living sky from the phone's Sky.kt: night at 0, full day at 1. Stars fade out as the sun climbs, clouds drift in
 * once it's up, and the sun eases towards a new progress value instead of jumping.
 */

interface Star { x: number; y: number; size: number; speed: number; phase: number }
interface Cloud { x: number; y: number; scale: number; speed: number; alpha: number }

function seeded(seed: number) {
  let s = seed;
  return () => ((s = (s * 16807) % 2147483647) - 1) / 2147483646;
}

const rand = seeded(20240611);
const STARS: Star[] = Array.from({ length: 70 }, () => ({
  x: rand(), y: rand() * 0.68, size: 0.35 + rand() * 0.9, speed: 0.6 + rand() * 1.8, phase: rand() * Math.PI * 2,
}));
const CLOUDS: Cloud[] = [
  { x: 0.12, y: 0.2, scale: 1, speed: 0.006, alpha: 0.85 },
  { x: 0.62, y: 0.12, scale: 0.75, speed: 0.009, alpha: 0.7 },
  { x: 0.95, y: 0.32, scale: 0.6, speed: 0.012, alpha: 0.6 },
];

function rgba(hex: string, a: number) {
  const n = parseInt(hex.slice(1), 16);
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`;
}

const easeOutCubic = (t: number) => 1 - (1 - t) ** 3;

function draw(ctx: CanvasRenderingContext2D, w: number, h: number, progress: number, time: number, hillFraction: number) {
  const p = Math.min(1, Math.max(0, progress));
  const stop = skyAt(p);

  const sky = ctx.createLinearGradient(0, 0, 0, h);
  sky.addColorStop(0, stop.top);
  sky.addColorStop(0.62, stop.mid);
  sky.addColorStop(1, stop.horizon);
  ctx.fillStyle = sky;
  ctx.fillRect(0, 0, w, h);

  const starAlpha = Math.min(1, Math.max(0, 1 - p / 0.55));
  if (starAlpha > 0.01) {
    const density = Math.min(w, h) / 200;
    for (const s of STARS) {
      const twinkle = 0.55 + 0.45 * Math.sin(time * s.speed + s.phase);
      ctx.fillStyle = `rgba(255,255,255,${starAlpha * twinkle})`;
      ctx.beginPath();
      ctx.arc(s.x * w, s.y * h, s.size * density, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  // The moon sets as the sun rises.
  const moonAlpha = Math.min(1, Math.max(0, 1 - p / 0.45));
  if (moonAlpha > 0.01) {
    const r = Math.min(w, h) * 0.055;
    const mx = w * 0.8;
    const my = h * (0.2 + p * 0.5);
    // A crescent: the moon's disc minus an offset disc, clipped to the moon.
    ctx.save();
    ctx.globalAlpha = moonAlpha;
    ctx.fillStyle = "#F4F1E6";
    ctx.beginPath();
    ctx.arc(mx, my, r, 0, Math.PI * 2);
    ctx.clip();
    ctx.beginPath();
    ctx.arc(mx, my, r, 0, Math.PI * 2);
    const sx = mx + r * 0.45;
    const sy = my - r * 0.25;
    ctx.moveTo(sx + r * 0.88, sy);
    ctx.arc(sx, sy, r * 0.88, 0, Math.PI * 2);
    ctx.fill("evenodd");
    ctx.restore();
  }

  const horizonY = h * (1 - hillFraction);
  const sunR = Math.min(w, h) * 0.12;
  const sunStart = horizonY + sunR * 1.15;
  const sunEnd = h * 0.24;
  const sunY = sunStart + (sunEnd - sunStart) * easeOutCubic(p);
  const sunX = w * 0.5;
  const glowAlpha = 0.28 + 0.3 * (1 - p);
  const glow = ctx.createRadialGradient(sunX, sunY, 0, sunX, sunY, sunR * 3.4);
  glow.addColorStop(0, rgba(stop.sun, glowAlpha));
  glow.addColorStop(0.45, rgba(stop.sun, glowAlpha * 0.35));
  glow.addColorStop(1, rgba(stop.sun, 0));
  ctx.fillStyle = glow;
  ctx.beginPath();
  ctx.arc(sunX, sunY, sunR * 3.4, 0, Math.PI * 2);
  ctx.fill();
  const disc = ctx.createLinearGradient(0, sunY - sunR, 0, sunY + sunR);
  disc.addColorStop(0, "#FFF3E0");
  disc.addColorStop(1, stop.sun);
  ctx.fillStyle = disc;
  ctx.beginPath();
  ctx.arc(sunX, sunY, sunR, 0, Math.PI * 2);
  ctx.fill();

  const haze = ctx.createLinearGradient(0, horizonY - h * 0.25, 0, horizonY);
  haze.addColorStop(0, rgba(stop.horizon, 0));
  haze.addColorStop(1, rgba(stop.horizon, 0.55));
  ctx.fillStyle = haze;
  ctx.fillRect(0, horizonY - h * 0.25, w, h * 0.25);

  const cloudAlpha = Math.min(1, Math.max(0, (p - 0.5) / 0.5));
  if (cloudAlpha > 0.01) {
    for (const c of CLOUDS) {
      const span = w * 1.4;
      const cx = ((c.x * w + time * c.speed * w) % span) - w * 0.2;
      const r = Math.min(w, h) * 0.16 * c.scale;
      ctx.fillStyle = `rgba(255,255,255,${cloudAlpha * c.alpha * 0.9})`;
      ctx.beginPath();
      ctx.ellipse(cx, c.y * h, r * 1.1, r * 0.38, 0, 0, Math.PI * 2);
      ctx.arc(cx - r * 0.35, c.y * h - r * 0.12, r * 0.38, 0, Math.PI * 2);
      ctx.arc(cx + r * 0.2, c.y * h - r * 0.24, r * 0.48, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  ctx.fillStyle = stop.hillBack;
  ctx.beginPath();
  ctx.moveTo(0, horizonY + h * 0.02);
  ctx.bezierCurveTo(w * 0.18, horizonY - h * 0.07, w * 0.34, horizonY - h * 0.05, w * 0.52, horizonY + h * 0.01);
  ctx.bezierCurveTo(w * 0.7, horizonY + h * 0.06, w * 0.86, horizonY - h * 0.02, w, horizonY - h * 0.05);
  ctx.lineTo(w, h);
  ctx.lineTo(0, h);
  ctx.closePath();
  ctx.fill();

  const y = horizonY + h * 0.09;
  ctx.fillStyle = stop.hillFront;
  ctx.beginPath();
  ctx.moveTo(0, y + h * 0.03);
  ctx.bezierCurveTo(w * 0.22, y - h * 0.05, w * 0.4, y - h * 0.06, w * 0.6, y);
  ctx.bezierCurveTo(w * 0.78, y + h * 0.05, w * 0.9, y + h * 0.02, w, y - h * 0.02);
  ctx.lineTo(w, h);
  ctx.lineTo(0, h);
  ctx.closePath();
  ctx.fill();
}

export function Sky({ progress, className, hillFraction = 0.24 }: { progress: number; className?: string; hillFraction?: number }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const target = useRef(progress);
  target.current = progress;

  useEffect(() => {
    const el = canvas.current;
    const ctx = el?.getContext("2d");
    if (!el || !ctx) return;
    const still = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    let shown = still ? target.current : 0;
    let last = performance.now();
    let frame = 0;
    const tick = (now: number) => {
      const dt = Math.min(0.1, (now - last) / 1000);
      last = now;
      shown = still ? target.current : shown + (target.current - shown) * (1 - Math.exp(-dt * 2.5));
      const dpr = window.devicePixelRatio || 1;
      const w = el.clientWidth;
      const h = el.clientHeight;
      if (el.width !== Math.round(w * dpr) || el.height !== Math.round(h * dpr)) {
        el.width = Math.round(w * dpr);
        el.height = Math.round(h * dpr);
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      draw(ctx, w, h, shown, still ? 0 : now / 1000, hillFraction);
      frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [hillFraction]);

  return <canvas ref={canvas} className={className} aria-hidden="true" />;
}
