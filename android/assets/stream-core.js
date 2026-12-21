/* Órbita: input coalescing and bounded decoder work. No network or credentials. */
export function frameGeometry(sw, sh, vw, vh, mode = 'fit', zoom = 1) {
    if (![sw, sh, vw, vh].every(n => Number.isFinite(n) && n > 0))
        throw new RangeError('Invalid video dimensions');
    const scale = (mode === 'fill' ? Math.max(vw / sw, vh / sh) : Math.min(vw / sw, vh / sh))
        * Math.max(1, Number.isFinite(zoom) ? zoom : 1);
    const width = sw * scale, height = sh * scale;
    return {width, height, desktopWidth: Math.max(vw, Math.ceil(width)),
            desktopHeight: Math.max(vh, Math.ceil(height))};
}

export class LatestPointer {
    constructor(send, {clock = () => performance.now(), schedule = setTimeout,
                       cancel = clearTimeout, interval = 8} = {}) {
        Object.assign(this, {sendPacket: send, clock, schedule, cancelTimer: cancel, interval});
        this.last = -Infinity;
        this.timer = null;
        this.pending = null;
    }
    cancel() {
        if (this.timer !== null) this.cancelTimer(this.timer);
        this.timer = null;
        this.pending = null;
    }
    send(point, mask) {
        this.cancel();
        this.last = this.clock();
        this.sendPacket(point, mask, true);
    }
    move(point, mask) {
        this.pending = {point, mask};
        const remaining = this.interval - (this.clock() - this.last);
        if (remaining <= 0) {
            this.cancel();
            this.last = this.clock();
            this.sendPacket(point, mask, false);
        } else if (this.timer === null) {
            this.timer = this.schedule(() => {
                const next = this.pending;
                this.timer = null;
                this.pending = null;
                if (next) {
                    this.last = this.clock();
                    this.sendPacket(next.point, next.mask, false);
                }
            }, remaining);
        }
    }
}

export class DecodeBudget {
    constructor(limit = 4) { this.limit = limit; this.reset(); }
    reset() { this.waiting = true; this.hasFrames = false; this.warmed = false; }
    output() { this.warmed = true; }
    accept(key, queued) {
        // Allow codec initialization to complete before enforcing the steady-state budget.
        if (queued > (this.warmed ? this.limit : 12)) this.waiting = true;
        if (this.waiting && !key) return {decode: false, reset: false};
        const reset = this.waiting && this.hasFrames;
        if (reset) this.warmed = false;
        this.hasFrames = true;
        this.waiting = false;
        return {decode: true, reset};
    }
}
