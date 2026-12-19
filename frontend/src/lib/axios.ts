import axios from 'axios';

const apiBasePath: string = import.meta.env.VITE_API_BASE_PATH || '/api/v1';

/**
 * Shared HTTP client. Feature-owned API functions import this client;
 * components and hooks never talk to Axios directly.
 */
export const httpClient = axios.create({
  baseURL: apiBasePath,
  timeout: 10_000,
  headers: {
    Accept: 'application/json',
  },
});
