// Re-export the native module. On web, it will be resolved to WhisperTranscriberModule.web.ts
// and on native platforms to WhisperTranscriberModule.ts
export { default } from './src/WhisperTranscriberModule';
export * from './src/WhisperTranscriber.types';
