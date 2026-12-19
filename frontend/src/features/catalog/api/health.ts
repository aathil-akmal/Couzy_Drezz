import { httpClient } from '../../../lib/axios';

export interface HealthResponse {
  status: string;
  version: string;
}

/** Feature-owned API call: the only place that knows the health endpoint shape. */
export async function fetchHealth(
  signal?: AbortSignal,
): Promise<HealthResponse> {
  const { data } = await httpClient.get<HealthResponse>('/health', { signal });
  return data;
}
