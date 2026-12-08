export type JobState = 'idle' | 'loading' | 'running' | 'stopped' | 'completed' | 'failed' | 'timeout';

export type ProgressEvent = {
  offsetUs: number;
  durationUs: number;
  segmentCount: number;
  windowMillis: number;
  pssKb: number;
};

export type StateEvent = { state: JobState; message?: string | null };

export type Status = {
  state: JobState;
  offsetUs: number;
  durationUs: number;
  segmentCount: number;
  done: boolean;
  hasCheckpoint: boolean;
  userStopped: boolean;
  fileUri?: string | null;
  modelId?: ModelId | null;
  /** Failed runs in a row since a window last finished, and why the last one failed. */
  failures: number;
  lastError?: string | null;
};

export type ModelId = 'base' | 'tiny';

/** One transcript line: start and end in microseconds, and text. */
export type Segment = { s: number; e: number; t: string };

export type ExitReason = { timestamp: number; reason: string; description: string; pssKb: number };

export type WhisperTranscriberModuleEvents = {
  onProgress: (e: ProgressEvent) => void;
  onState: (e: StateEvent) => void;
};
