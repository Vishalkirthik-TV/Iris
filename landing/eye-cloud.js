(() => {
  const canvas = document.getElementById("eye-canvas");
  if (!canvas) return;
  const ctx = canvas.getContext("2d", { alpha: true });
  if (!ctx) return;

  const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  const isMobile = window.innerWidth < 768;

  // Deterministic pseudo-random for consistent, zero-jitter point distribution
  let seed = 1337;
  function rand() {
    seed = (seed * 16807) % 2147483647;
    return (seed - 1) / 2147483646;
  }

  const points = [];
  const scleralCount = isMobile ? 360 : 620;
  const lidCount = isMobile ? 160 : 260;
  const irisCount = isMobile ? 380 : 640;
  const pupilCount = isMobile ? 70 : 120;
  const dustCount = isMobile ? 50 : 90;

  // 1. Sclera almond shell (curved 3D dome masked by upper/lower eyelid envelope)
  for (let i = 0; i < scleralCount; i++) {
    const u = (rand() * 2 - 1) * 1.38;
    const maxV = Math.cos((u / 1.42) * (Math.PI * 0.5)) * 0.62;
    const v = (rand() * 2 - 1) * maxV;
    const r = Math.hypot(u * 0.72, v * 1.15);
    if (r < 0.44 || r > 1.04) continue;
    const z = Math.sqrt(Math.max(0.02, 1.05 - u * u * 0.36 - v * v * 0.9)) * 0.52;
    points.push({
      x: u,
      y: v,
      z,
      size: 1.0 + rand() * 1.25,
      layer: "sclera",
      phase: rand() * Math.PI * 2,
      baseAlpha: 0.22 + (1 - r) * 0.32,
      color: rand() > 0.75 ? "255, 198, 204" : "230, 52, 74",
    });
  }

  // 2. Precision upper & lower eyelid contour arcs
  for (let i = 0; i < lidCount; i++) {
    const t = i / (lidCount - 1);
    const u = (t * 2 - 1) * 1.42;
    const arch = Math.cos((u / 1.44) * (Math.PI * 0.5)) * 0.64;
    const z = Math.sqrt(Math.max(0.01, 1.0 - (u / 1.46) * (u / 1.46))) * 0.34;
    points.push({
      x: u,
      y: arch + (rand() - 0.5) * 0.02,
      z,
      size: 1.3 + rand() * 0.9,
      layer: "lid",
      phase: rand() * Math.PI * 2,
      baseAlpha: 0.52,
      color: "255, 110, 126",
    });
    points.push({
      x: u,
      y: -arch + (rand() - 0.5) * 0.02,
      z,
      size: 1.3 + rand() * 0.9,
      layer: "lid",
      phase: rand() * Math.PI * 2,
      baseAlpha: 0.46,
      color: "255, 92, 110",
    });
  }

  // 3. Concave 3D iris lattice (radial fibers + golden spiral)
  const goldenAngle = Math.PI * (3 - Math.sqrt(5));
  for (let i = 0; i < irisCount; i++) {
    const frac = i / irisCount;
    const r = 0.18 + Math.sqrt(frac) * 0.29;
    const theta = i * goldenAngle + (rand() - 0.5) * 0.08;
    const x = Math.cos(theta) * r;
    const y = Math.sin(theta) * r;
    // Slight concave bowl toward pupil, curving forward at limbal ring
    const z = 0.52 + (r - 0.18) * 0.25 + Math.sin(theta * 14) * 0.012;
    const isRim = r > 0.42;
    points.push({
      x,
      y,
      z,
      size: isRim ? 1.85 : 1.15 + rand() * 1.1,
      layer: "iris",
      phase: theta,
      baseAlpha: isRim ? 0.85 : 0.45 + rand() * 0.4,
      color: isRim ? "255, 74, 96" : rand() > 0.45 ? "255, 59, 86" : "212, 24, 52",
    });
  }

  // 4. Deep pupil ring + specular highlight cluster
  for (let i = 0; i < pupilCount; i++) {
    const theta = (i / pupilCount) * Math.PI * 2;
    const r = 0.145 + rand() * 0.032;
    points.push({
      x: Math.cos(theta) * r,
      y: Math.sin(theta) * r,
      z: 0.50,
      size: 1.5,
      layer: "pupil",
      phase: theta,
      baseAlpha: 0.72,
      color: "255, 168, 178",
    });
  }
  // Specular corneal glint (upper-right)
  for (let i = 0; i < 18; i++) {
    points.push({
      x: 0.11 + (rand() - 0.5) * 0.055,
      y: -0.10 + (rand() - 0.5) * 0.055,
      z: 0.62,
      size: 1.7 + rand() * 1.4,
      layer: "glint",
      phase: rand() * 6.28,
      baseAlpha: 0.92,
      color: "255, 240, 242",
    });
  }

  // 5. Outer ambient depth dust
  for (let i = 0; i < dustCount; i++) {
    const theta = rand() * Math.PI * 2;
    const rad = 1.05 + rand() * 0.75;
    points.push({
      x: Math.cos(theta) * rad,
      y: Math.sin(theta) * rad * 0.65,
      z: (rand() - 0.5) * 0.6,
      size: 0.9 + rand() * 1.0,
      layer: "dust",
      phase: rand() * Math.PI * 2,
      baseAlpha: 0.16 + rand() * 0.16,
      color: "230, 52, 74",
    });
  }

  let width = 0;
  let height = 0;
  let dpr = 1;
  let pointerX = 0;
  let pointerY = 0;
  let pointerActive = false;
  let targetYaw = 0;
  let targetPitch = 0;
  let yaw = 0;
  let pitch = 0;

  const pulses = [];

  window.eyeCloudPulse = function eyeCloudPulse(pan = 0) {
    pulses.push({
      radius: 0.15,
      alpha: 0.95,
      originX: Math.max(-0.9, Math.min(0.9, pan)) * 0.55,
    });
    targetYaw = Math.max(-1, Math.min(1, pan)) * 0.36;
  };

  function resize() {
    const rect = canvas.getBoundingClientRect();
    dpr = Math.min(window.devicePixelRatio || 1, 2);
    width = rect.width;
    height = rect.height;
    canvas.width = Math.max(1, Math.floor(width * dpr));
    canvas.height = Math.max(1, Math.floor(height * dpr));
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  function updatePointer(clientX, clientY) {
    const rect = canvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    const nx = ((clientX - rect.left) / rect.width) * 2 - 1;
    const ny = ((clientY - rect.top) / rect.height) * 2 - 1;
    pointerX = clientX - rect.left;
    pointerY = clientY - rect.top;
    pointerActive = true;
    targetYaw = Math.max(-1, Math.min(1, nx)) * 0.44;
    targetPitch = Math.max(-1, Math.min(1, ny)) * 0.32;
  }

  window.addEventListener("pointermove", (e) => updatePointer(e.clientX, e.clientY), { passive: true });
  window.addEventListener("pointerleave", () => {
    pointerActive = false;
    targetYaw = 0;
    targetPitch = 0;
  });
  window.addEventListener("touchstart", (e) => {
    if (e.touches && e.touches[0]) {
      updatePointer(e.touches[0].clientX, e.touches[0].clientY);
    }
  }, { passive: true });
  window.addEventListener("touchmove", (e) => {
    if (e.touches && e.touches[0]) {
      updatePointer(e.touches[0].clientX, e.touches[0].clientY);
    }
  }, { passive: true });
  window.addEventListener("touchend", () => {
    pointerActive = false;
    targetYaw = 0;
    targetPitch = 0;
  }, { passive: true });

  window.addEventListener("resize", resize);
  window.addEventListener("orientationchange", () => window.setTimeout(resize, 120));
  if (typeof ResizeObserver === "function") {
    new ResizeObserver(resize).observe(canvas);
  }
  resize();

  let lastTime = performance.now();
  let autoPulseTimer = 0;

  function render(now) {
    const dt = Math.min(0.05, (now - lastTime) / 1000);
    lastTime = now;
    const t = now * 0.001;

    ctx.clearRect(0, 0, width, height);

    if (!reducedMotion) {
      const idleYaw = pointerActive ? 0 : Math.sin(t * 0.45) * 0.08;
      const idlePitch = pointerActive ? 0 : Math.cos(t * 0.38) * 0.05;
      yaw += (targetYaw + idleYaw - yaw) * 0.08;
      pitch += (targetPitch + idlePitch - pitch) * 0.08;

      autoPulseTimer += dt;
      if (autoPulseTimer > 4.2) {
        autoPulseTimer = 0;
        pulses.push({ radius: 0.16, alpha: 0.45, originX: 0 });
      }
    }

    // Update active sonar waves
    for (let i = pulses.length - 1; i >= 0; i--) {
      pulses[i].radius += dt * 1.15;
      pulses[i].alpha -= dt * 0.45;
      if (pulses[i].alpha <= 0) pulses.splice(i, 1);
    }

    const maxHorizontalScale = (width * 0.86) / 2.95;
    const isShortLandscape = height < 560 && width > height;
    const isPortraitMobile = width <= 768 && !isShortLandscape;

    let scale;
    let centerX = width * 0.5;
    let centerY;

    if (isShortLandscape) {
      scale = Math.min(maxHorizontalScale, height * 0.28);
      centerX = width * 0.68;
      centerY = height * 0.42;
    } else if (isPortraitMobile) {
      scale = Math.min(maxHorizontalScale, height * 0.21);
      centerY = Math.max(155, Math.min(height * 0.26, 225));
    } else {
      scale = Math.min(maxHorizontalScale, height * 0.34);
      centerY = height * 0.40;
    }

    const repulseRadius = width < 640 ? 75 : 115;
    const cosY = Math.cos(yaw);
    const sinY = Math.sin(yaw);
    const cosX = Math.cos(pitch);
    const sinX = Math.sin(pitch);

    for (let i = 0; i < points.length; i++) {
      const p = points[i];
      let px = p.x;
      let py = p.y;
      let pz = p.z;

      if (!reducedMotion) {
        if (p.layer === "iris") {
          // Subtle living iris micro-pulse + deeper parallax
          const breathe = 1 + Math.sin(t * 1.9 + p.phase) * 0.022;
          px *= breathe;
          py *= breathe;
          px += yaw * 0.14;
          py += pitch * 0.14;
        } else if (p.layer === "pupil" || p.layer === "glint") {
          px += yaw * 0.16;
          py += pitch * 0.16;
        } else if (p.layer === "dust") {
          py += Math.sin(t * 0.6 + p.phase) * 0.03;
        }
      }

      // Rotate Y (yaw) then X (pitch)
      const x1 = px * cosY - pz * sinY;
      const z1 = px * sinY + pz * cosY;
      const y2 = py * cosX - z1 * sinX;
      const z2 = py * sinX + z1 * cosX;

      const persp = 2.6 / (2.6 - z2);
      let sx = centerX + x1 * scale * persp;
      let sy = centerY + y2 * scale * persp;

      // Flexible cursor repulsion & crimson highlight
      let boost = 0;
      if (pointerActive && !reducedMotion) {
        const dx = sx - pointerX;
        const dy = sy - pointerY;
        const distSq = dx * dx + dy * dy;
        const radius = repulseRadius;
        if (distSq < radius * radius && distSq > 1) {
          const dist = Math.sqrt(distSq);
          const force = (1 - dist / radius);
          sx += (dx / dist) * force * 16;
          sy += (dy / dist) * force * 16;
          boost = force * 0.45;
        }
      }

      // Sonar pulse ring highlight
      for (let w = 0; w < pulses.length; w++) {
        const pulse = pulses[w];
        const dr = Math.abs(Math.hypot(p.x - pulse.originX, p.y) - pulse.radius);
        if (dr < 0.085) {
          boost = Math.max(boost, (1 - dr / 0.085) * pulse.alpha * 0.75);
        }
      }

      const alpha = Math.min(1, p.baseAlpha * (0.68 + z2 * 0.55) + boost);
      const radius = p.size * persp * (1 + boost * 0.65);

      ctx.fillStyle = `rgba(${p.color}, ${alpha.toFixed(3)})`;
      ctx.beginPath();
      ctx.arc(sx, sy, radius, 0, Math.PI * 2);
      ctx.fill();
    }

    if (!reducedMotion) {
      window.requestAnimationFrame(render);
    }
  }

  if (reducedMotion) {
    render(performance.now());
  } else {
    window.requestAnimationFrame(render);
  }
})();
