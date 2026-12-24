export const env = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? '/api',
  oidcAuthority: import.meta.env.VITE_OIDC_AUTHORITY ?? 'http://localhost:8180/realms/voyager',
  oidcClientId: import.meta.env.VITE_OIDC_CLIENT_ID ?? 'voyager-ui',
  wsUrl:
    import.meta.env.VITE_WS_URL ??
    `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`,
} as const
