function fn() {
  // Values come from system properties set by KarateApiTest; the defaults allow running the
  // features against a locally started instance.
  return {
    baseUrl: karate.properties['baseUrl'] || 'http://localhost:8080',
    adminEmail: karate.properties['adminEmail'] || 'admin@autopass.local',
    adminPassword: karate.properties['adminPassword'] || 'admin-local-123',
    password: 'senha-segura'
  };
}
