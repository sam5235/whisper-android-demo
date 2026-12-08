import { expect, test } from '@jest/globals';
import { PAGE, needsTranscriptRefresh } from './transcript';

test('new lines while the first page is filling show up', () => {
  expect(needsTranscriptRefresh(0, 12)).toBe(true);
  expect(needsTranscriptRefresh(12, 49)).toBe(true);
  expect(needsTranscriptRefresh(49, 60)).toBe(true);
});

test('no reload when nothing changed or the first page is already full', () => {
  expect(needsTranscriptRefresh(12, 12)).toBe(false);
  expect(needsTranscriptRefresh(PAGE, PAGE + 9)).toBe(false);
  expect(needsTranscriptRefresh(900, 912)).toBe(false);
});
