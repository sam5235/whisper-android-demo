/** Lines read from disk at a time. */
export const PAGE = 50;

/** While a job runs, reload the list only until its first page is full; later lines load on scroll. */
export function needsTranscriptRefresh(prevCount: number, count: number): boolean {
  return count !== prevCount && prevCount < PAGE;
}
