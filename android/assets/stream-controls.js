/** Shared floating controls for native video, WebCodecs and noVNC. */
export function installStreamControls() {
    const el = id => document.getElementById(id);
    const orb = el('reveal'), menu = el('toolbar');
    const display = el('displayOptions'), shortcuts = el('shortcuts');
    const panels = [menu, display, shortcuts];
    let drag = null, suppressClickUntil = 0;

    function closePanels() {
        for (const panel of panels) panel.hidden = true;
        orb.setAttribute('aria-expanded', 'false');
        el('displayMenu').setAttribute('aria-expanded', 'false');
        el('tools').setAttribute('aria-pressed', 'false');
    }
    function positionPanels() {
        const rect = orb.getBoundingClientRect();
        const width = window.visualViewport?.width || innerWidth;
        const height = window.visualViewport?.height || innerHeight;
        for (const panel of panels) {
            if (panel.hidden) continue;
            const box = panel.getBoundingClientRect();
            const beside = rect.right + 8 + box.width <= width - 8 ? rect.right + 8 : rect.left - box.width - 8;
            panel.style.left = Math.max(8, Math.min(beside, width - box.width - 8)) + 'px';
            panel.style.top = Math.max(8, Math.min(rect.top - box.height / 2 + rect.height / 2, height - box.height - 8)) + 'px';
        }
    }
    function clampOrb() {
        const rect = orb.getBoundingClientRect();
        const width = window.visualViewport?.width || innerWidth;
        const height = window.visualViewport?.height || innerHeight;
        orb.style.left = Math.max(8, Math.min(rect.left, width - rect.width - 8)) + 'px';
        orb.style.top = Math.max(8, Math.min(rect.top, height - rect.height - 8)) + 'px';
        positionPanels();
    }
    function show(panel) {
        const open = !panel.hidden;
        closePanels();
        if (!open) {
            panel.hidden = false;
            orb.setAttribute('aria-expanded', 'true');
            positionPanels();
        }
    }

    orb.onpointerdown = event => {
        event.stopPropagation();
        const rect = orb.getBoundingClientRect();
        drag = { id: event.pointerId, x: event.clientX, y: event.clientY, left: rect.left, top: rect.top, moved: false };
        orb.setPointerCapture(event.pointerId);
    };
    orb.onpointermove = event => {
        if (!drag || event.pointerId !== drag.id) return;
        event.stopPropagation();
        const dx = event.clientX - drag.x, dy = event.clientY - drag.y;
        if (Math.hypot(dx, dy) > 6) drag.moved = true;
        if (drag.moved) {
            closePanels();
            orb.style.left = drag.left + dx + 'px';
            orb.style.top = drag.top + dy + 'px';
            clampOrb();
        }
    };
    orb.onpointerup = event => {
        event.stopPropagation();
        if (drag?.moved) suppressClickUntil = performance.now() + 350;
        drag = null;
    };
    orb.onpointercancel = () => { drag = null; suppressClickUntil = performance.now() + 350; };
    orb.onclick = event => {
        event.stopPropagation();
        if (performance.now() >= suppressClickUntil) show(menu);
    };
    el('displayMenu').onclick = () => { show(display); el('displayMenu').setAttribute('aria-expanded', String(!display.hidden)); };
    el('tools').onclick = () => { show(shortcuts); el('tools').setAttribute('aria-pressed', String(!shortcuts.hidden)); };
    el('closeDisplay').onclick = closePanels;
    el('closeShortcuts').onclick = closePanels;
    el('leave').onclick = () => {
        closePanels();
        el('disconnect').click();
        window.OrbitaDisplay?.leave();
    };
    const fullscreenState = window.setFullscreenState;
    window.setFullscreenState = value => {
        closePanels();
        fullscreenState(value);
        el('fullscreen').textContent = value ? 'Mostrar barras do Android' : 'Tela cheia';
        requestAnimationFrame(clampOrb);
    };
    el('fullscreen').onclick = () => {
        const value = !document.body.classList.contains('full');
        if (window.OrbitaDisplay) window.OrbitaDisplay.fullscreen(value);
        else window.setFullscreenState(value);
    };
    window.handleBack = () => {
        if (panels.some(panel => !panel.hidden)) { closePanels(); orb.focus(); }
        else { el('disconnect').click(); window.OrbitaDisplay?.leave(); }
    };
    document.addEventListener('pointerdown', event => {
        if (!panels.some(panel => !panel.hidden) || orb.contains(event.target) || panels.some(panel => panel.contains(event.target))) return;
        closePanels();
        // Dismissing a panel must not also click the remote desktop beneath it.
        if (el('stage').contains(event.target)) { event.preventDefault(); event.stopImmediatePropagation(); }
    }, true);
    window.addEventListener('resize', clampOrb);
    window.visualViewport?.addEventListener('resize', clampOrb);
    closePanels();
    requestAnimationFrame(clampOrb);
}
