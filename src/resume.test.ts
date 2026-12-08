import { expect, test } from '@jest/globals';
import type { Status } from '../modules/whisper-transcriber';
import { MAX_AUTO_RETRIES, resumeInfo, shouldAutoResume } from './resume';

const killed: Status = {
  state: 'stopped', offsetUs: 3.6e9, durationUs: 36e9, segmentCount: 900, done: false,
  hasCheckpoint: true, userStopped: false, fileUri: 'file:///books/a.m4b', modelId: 'base',
  failures: 0, lastError: null,
};

test('a killed job resumes by itself', () => {
  expect(shouldAutoResume(killed)).toBe(true);
});

test('a job the user stopped, finished, or is running does not', () => {
  expect(shouldAutoResume({ ...killed, userStopped: true })).toBe(false);
  expect(shouldAutoResume({ ...killed, done: true })).toBe(false);
  expect(shouldAutoResume({ ...killed, state: 'running' })).toBe(false);
  expect(shouldAutoResume({ ...killed, state: 'loading' })).toBe(false);
  expect(shouldAutoResume({ ...killed, fileUri: null })).toBe(false);
});

test('auto-resume gives up after repeated failures', () => {
  expect(MAX_AUTO_RETRIES).toBe(3);
  expect(shouldAutoResume({ ...killed, failures: 2 })).toBe(true);
  expect(shouldAutoResume({ ...killed, failures: 3 })).toBe(false);
});

test('no checkpoint: Start, nothing to lose', () => {
  expect(resumeInfo({ ...killed, hasCheckpoint: false }, 'tiny', 'file:///b.mp3'))
    .toEqual({ label: 'Start', discardsTranscript: false });
  expect(resumeInfo(null, 'base', null)).toEqual({ label: 'Start', discardsTranscript: false });
});

test('same book and model: Resume keeps the transcript', () => {
  expect(resumeInfo(killed, 'base', null)).toEqual({ label: 'Resume', discardsTranscript: false });
  expect(resumeInfo(killed, 'base', killed.fileUri!)).toEqual({ label: 'Resume', discardsTranscript: false });
});

test('a different model or book replaces the transcript', () => {
  expect(resumeInfo(killed, 'tiny', null)).toEqual({ label: 'Start new', discardsTranscript: true });
  expect(resumeInfo(killed, 'base', 'file:///books/b.mp3')).toEqual({ label: 'Start new', discardsTranscript: true });
});

test('a finished book: Start over replaces the transcript', () => {
  expect(resumeInfo({ ...killed, done: true }, 'base', null)).toEqual({ label: 'Start over', discardsTranscript: true });
});
