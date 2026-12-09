import { expect, test } from '@jest/globals';
import { tapAction } from './playback';

test('tapping a line plays the book from that line', () => {
  expect(tapAction(null, 754_320_000)).toEqual({ kind: 'play', seconds: 754.32 });
});

test('tapping another line jumps there', () => {
  expect(tapAction({ startUs: 10_000_000, playing: true }, 42_500_000)).toEqual({ kind: 'play', seconds: 42.5 });
});

test('tapping the playing line pauses, tapping it again resumes', () => {
  expect(tapAction({ startUs: 42_500_000, playing: true }, 42_500_000)).toEqual({ kind: 'pause' });
  expect(tapAction({ startUs: 42_500_000, playing: false }, 42_500_000)).toEqual({ kind: 'resume' });
});
