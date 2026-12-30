// Touch gestures produce the same bounded mouse packets as physical input.
export class TouchControl {
    constructor({locate, relative, current, move, send, show, clock = () => performance.now()}) {
        Object.assign(this, {locate, relative, current, move, send, show, clock});
        this.fingers = new Map();
        this.mode = 'direct';
        this.lastTap = -Infinity;
        this.point = null;
    }
    setMode(mode) {
        this.cancel();
        this.mode = mode === 'trackpad' ? 'trackpad' : 'direct';
        this.point = null;
    }
    cancel() {
        clearTimeout(this.hold);
        if (this.dragging) this.send(this.point, 0);
        this.fingers.clear();
        this.start = null;
        this.dragging = this.multi = this.moved = false;
        this.lastTap = -Infinity;
    }
    click(mask) {
        this.send(this.point, mask);
        this.send(this.point, 0);
    }
    centerY() {
        return [...this.fingers.values()].reduce((sum, finger) => sum + finger.y, 0) / this.fingers.size;
    }
    down(id, x, y) {
        this.fingers.set(id, {x, y});
        if (this.fingers.size>1) {
            clearTimeout(this.hold);
            if (this.dragging) this.send(this.point, 0);
            this.dragging = false;
            this.multi = true;
            this.scrollY = this.centerY();
            this.lastTap = -Infinity;
            return;
        }
        this.start = {x, y};
        this.moved = this.multi = false;
        this.point = this.mode==='direct' ? this.locate(x, y) : this.current();
        this.show(this.point);
        if (this.mode==='trackpad' && this.clock()-this.lastTap<300) {
            this.dragging = true;
            this.lastTap = -Infinity;
            this.send(this.point, 1);
            return;
        }
        this.hold = setTimeout(() => {
            if (this.start && !this.moved && !this.multi && !this.dragging) {
                this.click(4);
                this.start = null;
                this.lastTap = -Infinity;
            }
        }, 500);
    }
    motion(id, x, y) {
        const previous = this.fingers.get(id);
        if (!previous) return;
        this.fingers.set(id, {x, y});
        if (this.multi) {
            if (this.fingers.size<2) return;
            const delta = this.centerY()-this.scrollY;
            if (Math.abs(delta)>=18) {
                this.click(delta>0 ? 8 : 16);
                this.scrollY += Math.sign(delta)*18;
            }
            return;
        }
        if (!this.start) return;
        if (!this.moved && Math.hypot(x-this.start.x,y-this.start.y)<7) return;
        clearTimeout(this.hold);
        if (!this.moved && this.mode==='direct') {
            this.dragging = true;
            this.send(this.point, 1);
        }
        const origin = this.moved ? previous : this.start;
        this.moved = true;
        this.point = this.mode==='direct' ? this.locate(x,y) : this.relative(this.point,x-origin.x,y-origin.y);
        this.show(this.point);
        this.move(this.point, this.dragging ? 1 : 0);
    }
    up(id, x, y) {
        if (!this.fingers.delete(id)) return;
        clearTimeout(this.hold);
        if (this.fingers.size) return;
        if (!this.multi && this.start) {
            if (this.mode==='direct') this.point=this.locate(x,y);
            this.show(this.point);
            if (this.dragging) this.send(this.point, 0);
            else if (!this.moved) {
                this.click(1);
                this.lastTap = this.clock();
            } else {
                this.send(this.point, 0);
                this.lastTap = -Infinity;
            }
        }
        this.start = null;
        this.dragging = this.multi = this.moved = false;
    }
}
