import { afterEach, describe, expect, it, vi } from 'vitest';
import { loadRuntimeConfig, validateRuntimeConfig } from './runtimeConfig.js';

const validConfig = {
  authority: 'https://identity.example.test/realms/acorn',
  clientId: 'acorn',
  rolesClaim: 'realm_access.roles',
  parentRole: 'parent',
  childRole: 'child',
};

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('runtime OIDC configuration', () => {
  it('loads the config from the runtime endpoint without caching', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: true,
      json: async () => validConfig,
    }));

    await expect(loadRuntimeConfig()).resolves.toEqual(validConfig);
    expect(fetch).toHaveBeenCalledWith('/runtime-config', { cache: 'no-store' });
  });

  it('rejects a missing client ID instead of applying a local default', () => {
    expect(() => validateRuntimeConfig({ ...validConfig, clientId: '' }))
      .toThrow('OIDC client ID is required.');
  });

  it('rejects an invalid authority URL', () => {
    expect(() => validateRuntimeConfig({ ...validConfig, authority: 'localhost:8180' }))
      .toThrow('OIDC authority must be an absolute HTTP or HTTPS URL.');
  });

  it('rejects an empty role claim path segment', () => {
    expect(() => validateRuntimeConfig({ ...validConfig, rolesClaim: 'realm_access..roles' }))
      .toThrow('OIDC roles claim must be a non-empty dotted claim path.');
  });
});
