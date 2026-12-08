import { expect, test } from '@jest/globals';
import { Ring } from './ring';

test('keeps only the last cap items, in order', () => {
  const r = new Ring<number>(240);
  for (let i = 0; i < 1000; i++) r.push(i);
  const a = r.toArray();
  expect(a).toHaveLength(240);
  expect(a[0]).toBe(760);
  expect(a[239]).toBe(999);
});

test('length never exceeds cap', () => {
  const r = new Ring<number>(3);
  for (let i = 0; i < 10; i++) {
    r.push(i);
    expect(r.length).toBeLessThanOrEqual(3);
  }
});

test('empty ring gives an empty array', () => {
  expect(new Ring<number>(5).toArray()).toEqual([]);
});

test('partially filled ring keeps insertion order', () => {
  const r = new Ring<string>(5);
  r.push('a'); r.push('b');
  expect(r.toArray()).toEqual(['a', 'b']);
});
