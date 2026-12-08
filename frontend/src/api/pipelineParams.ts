/**
 * Builds URLSearchParams, skipping empty values and repeating array entries (e.g. multiple sort keys).
 */
export function toSearchParams(entries: Record<string, unknown>): URLSearchParams {
  const params = new URLSearchParams();
  Object.entries(entries).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '') return;
    if (Array.isArray(value)) {
      value
        .filter((item) => item !== undefined && item !== null && item !== '')
        .forEach((item) => params.append(key, String(item)));
    } else {
      params.append(key, String(value));
    }
  });
  return params;
}

/**
 * Unwraps the ApiResponse envelope, failing loudly when the server returns no payload.
 */
export function requireData<T>(data: T | undefined, what: string): T {
  if (data === undefined || data === null) {
    throw new Error(`Empty ${what} response from server.`);
  }
  return data;
}
