import { NativeModule, requireNativeModule } from 'expo';

import { ExitReason, ModelId, Segment, Status, WhisperTranscriberModuleEvents } from './WhisperTranscriber.types';

declare class WhisperTranscriberModule extends NativeModule<WhisperTranscriberModuleEvents> {
  ping(): string;
  /** fromUser: a tap clears the failure count; an automatic resume keeps it. */
  start(fileUri: string, modelId: ModelId, fromUser: boolean): Promise<void>;
  stop(): Promise<void>;
  getStatus(): Promise<Status>;
  readPage(page: number, pageSize: number): Promise<Segment[]>;
  getExitReasons(): Promise<ExitReason[]>;
  /** Absolute path of the folder the model files must be in. */
  modelDir(modelId: ModelId): Promise<string>;
  /** Deletes the checkpoint and transcript. */
  reset(): Promise<void>;
}

export default requireNativeModule<WhisperTranscriberModule>('WhisperTranscriber');
