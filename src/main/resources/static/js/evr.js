document.addEventListener('DOMContentLoaded', () => {
  // Initialize SignaturePad canvases
  document.querySelectorAll('.signature-pad-canvas').forEach((canvas) => {
    const targetInputId = canvas.dataset.target;
    const hiddenInput = targetInputId ? document.getElementById(targetInputId) : null;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let drawing = false;
    ctx.lineWidth = 2;
    ctx.lineCap = 'round';
    ctx.strokeStyle = '#0f172a';

    const getPos = (e) => {
      const rect = canvas.getBoundingClientRect();
      const clientX = e.touches ? e.touches[0].clientX : e.clientX;
      const clientY = e.touches ? e.touches[0].clientY : e.clientY;
      return {
        x: ((clientX - rect.left) / rect.width) * canvas.width,
        y: ((clientY - rect.top) / rect.height) * canvas.height,
      };
    };

    const start = (e) => {
      drawing = true;
      const pos = getPos(e);
      ctx.beginPath();
      ctx.moveTo(pos.x, pos.y);
      e.preventDefault();
    };

    const move = (e) => {
      if (!drawing) return;
      const pos = getPos(e);
      ctx.lineTo(pos.x, pos.y);
      ctx.stroke();
      if (hiddenInput) {
        hiddenInput.value = canvas.toDataURL('image/png');
      }
      e.preventDefault();
    };

    const end = () => {
      if (!drawing) return;
      drawing = false;
      if (hiddenInput) {
        hiddenInput.value = canvas.toDataURL('image/png');
      }
    };

    canvas.addEventListener('mousedown', start);
    canvas.addEventListener('mousemove', move);
    window.addEventListener('mouseup', end);
    canvas.addEventListener('touchstart', start, { passive: false });
    canvas.addEventListener('touchmove', move, { passive: false });
    canvas.addEventListener('touchend', end);
  });

  // Clear signature button
  document.querySelectorAll('[data-clear-signature]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const canvasId = btn.dataset.clearSignature;
      const canvas = document.getElementById(canvasId);
      if (!canvas) return;
      const ctx = canvas.getContext('2d');
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      const targetInputId = canvas.dataset.target;
      const hiddenInput = targetInputId ? document.getElementById(targetInputId) : null;
      if (hiddenInput) hiddenInput.value = '';
    });
  });

  // GPS Nearby Station Locator
  const gpsBtn = document.getElementById('evr-gps-btn');
  if (gpsBtn) {
    gpsBtn.addEventListener('click', () => {
      if (!navigator.geolocation) {
        alert('Trình duyệt không hỗ trợ định vị GPS.');
        return;
      }
      gpsBtn.disabled = true;
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          const latEl = document.getElementById('gps-lat');
          const lngEl = document.getElementById('gps-lng');
          if (latEl) latEl.value = pos.coords.latitude.toFixed(6);
          if (lngEl) lngEl.value = pos.coords.longitude.toFixed(6);
          gpsBtn.closest('form')?.submit();
        },
        () => {
          alert('Không thể lấy vị trí GPS. Bạn có thể nhập tọa độ thủ công.');
          gpsBtn.disabled = false;
        }
      );
    });
  }
});
