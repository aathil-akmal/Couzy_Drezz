import { QueryClient, type DefaultOptions } from '@tanstack/react-query';

const defaultOptions: DefaultOptions = {
  queries: {
    staleTime: 30_000,
    refetchOnWindowFocus: false,
    retry: 1,
  },
};

export function createQueryClient(options?: DefaultOptions): QueryClient {
  return new QueryClient({
    defaultOptions: options
      ? {
          queries: { ...defaultOptions.queries, ...options.queries },
          mutations: { ...defaultOptions.mutations, ...options.mutations },
        }
      : defaultOptions,
  });
}

/** The single application-wide QueryClient. Tests build their own. */
export const queryClient = createQueryClient();
