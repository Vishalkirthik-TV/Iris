(() => {
  const SHA256 = "a58d3afd77a9d5407680a246bb42966adf85b2b553204b199dff38f3613ee727";
  let audioCtx = null;

  function ensureAudioContext() {
    if (!audioCtx) {
      const AudioContextCtor = window.AudioContext || window.webkitAudioContext;
      if (!AudioContextCtor) return null;
      audioCtx = new AudioContextCtor();
    }
    if (audioCtx.state === "suspended") {
      audioCtx.resume();
    }
    return audioCtx;
  }

  function playSpatialEarcon(pan, distanceMeters) {
    const ctx = ensureAudioContext();
    if (!ctx) return false;

    const now = ctx.currentTime;
    const duration = 0.075;
    const clampedDist = Math.min(4.5, Math.max(0.4, distanceMeters));
    const proximity = 1 - (clampedDist - 0.4) / 4.1;
    const freqHz = 330 + proximity * 716;

    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = "sine";
    osc.frequency.setValueAtTime(freqHz, now);

    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.linearRampToValueAtTime(0.28, now + 0.015);
    gain.gain.exponentialRampToValueAtTime(0.0001, now + duration);

    if (typeof ctx.createStereoPanner === "function") {
      const panner = ctx.createStereoPanner();
      panner.pan.setValueAtTime(Math.max(-1, Math.min(1, pan)), now);
      osc.connect(gain).connect(panner).connect(ctx.destination);
    } else {
      osc.connect(gain).connect(ctx.destination);
    }

    osc.start(now);
    osc.stop(now + duration + 0.01);

    if (typeof window.eyeCloudPulse === "function") {
      window.eyeCloudPulse(pan);
    }
    return true;
  }

  function playSweep() {
    const steps = [
      { pan: -1.0, dist: 2.2, delayMs: 0, text: "Left · 2.2 m" },
      { pan: 0.0, dist: 1.4, delayMs: 220, text: "Center · 1.4 m" },
      { pan: 1.0, dist: 0.7, delayMs: 440, text: "Right · 0.7 m" },
    ];
    steps.forEach((step) => {
      window.setTimeout(() => {
        playSpatialEarcon(step.pan, step.dist);
        if (readout) readout.textContent = `Sweep: ${step.text}`;
      }, step.delayMs);
    });
  }

  const readout = document.getElementById("demo-readout");
  const pingPills = Array.from(document.querySelectorAll(".ping-pill[data-pan]"));

  pingPills.forEach((btn) => {
    btn.addEventListener("click", () => {
      const pan = parseFloat(btn.dataset.pan || "0");
      const dist = parseFloat(btn.dataset.dist || "1.5");
      const label = btn.dataset.label || "Ping";

      pingPills.forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");

      const ok = playSpatialEarcon(pan, dist);
      if (readout) {
        readout.textContent = ok ? `Ping: ${label}` : "Web Audio unavailable in this browser.";
      }
    });
  });

  const sweepBtn = document.getElementById("demo-sweep-btn");
  if (sweepBtn) {
    sweepBtn.addEventListener("click", playSweep);
  }

  const heroPingBtn = document.getElementById("hero-ping-btn");
  if (heroPingBtn) {
    heroPingBtn.addEventListener("click", playSweep);
  }

  const copyBtn = document.getElementById("copy-sha-btn");
  const liveStatus = document.getElementById("live-status");
  if (copyBtn) {
    copyBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(SHA256);
        copyBtn.textContent = "SHA-256 Copied";
        if (liveStatus) liveStatus.textContent = "Copied.";
        window.setTimeout(() => {
          copyBtn.textContent = "Copy SHA-256";
          if (liveStatus) liveStatus.textContent = "";
        }, 1800);
      } catch {
        if (liveStatus) liveStatus.textContent = SHA256.slice(0, 12) + "…";
      }
    });
  }
})();
