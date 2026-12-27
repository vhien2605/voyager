export const env = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? '/api',
  oidcAuthority: import.meta.env.VITE_OIDC_AUTHORITY ?? 'http://localhost:8180/realms/voyager',
  oidcClientId: import.meta.env.VITE_OIDC_CLIENT_ID ?? 'voyager-ui',
  wsUrl:
    import.meta.env.VITE_WS_URL ??
    `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`,
  /** Nền bản đồ (trip-core ADR-035); mặc định tile của OpenStreetMap. */
  mapTileUrl: import.meta.env.VITE_MAP_TILE_URL || 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
} as const
