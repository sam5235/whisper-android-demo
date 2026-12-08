/** Fixed-capacity buffer that keeps the most recent `cap` items. Memory stays bounded however long the job runs. */
export class Ring<T> {
  private items: T[] = [];
  private start = 0;

  constructor(private readonly cap: number) {}

  push(x: T): void {
    if (this.items.length < this.cap) {
      this.items.push(x);
    } else {
      this.items[this.start] = x;
      this.start = (this.start + 1) % this.cap;
    }
  }

  toArray(): T[] {
    return this.items.slice(this.start).concat(this.items.slice(0, this.start));
  }

  get length(): number {
    return this.items.length;
  }
}
