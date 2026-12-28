const environments = ["hahtuva", "dev", "qa", "prod"] as const;
type EnvironmentName = (typeof environments)[number];

export type AutoScalingLimits = {
  min: number;
  max: number;
};
export type Config = {
  apiTaskCpu: number;
  batchTaskCpu: number;
  serviceTaskMemoryMiB: number;
  henkiloUiTaskCpu: number;
  henkiloUiTaskMemoryMiB: number;
  oauthDomainName: string;
  tiedotuspalveluDomain: string;
  opintopolkuHost: string;
  virkailijaHost: string;
  apiCapacity: AutoScalingLimits;
  batchCapacity: AutoScalingLimits;
  features: {
    vtj: boolean;
    henkiloUiCasLogout: boolean;
    "oppijanumerorekisteri.tasks.datantuonti.export.enabled": boolean;
    "oppijanumerorekisteri.tasks.datantuonti.import.enabled": boolean;
    "oppijanumerorekisteri.tasks.testidatantuonti.import.enabled": boolean;
    "oppijanumerorekisteri.tasks.henkilo-export.enabled": boolean;
    "oppijanumerorekisteri.tasks.koski-datantuonnin-muokkaus.enabled": boolean;
    "oppijanumerorekisteri.tasks.audit-cleanup.enabled": boolean;
  };
  lampiExport?: {
    enabled: boolean;
    bucketName: string;
  };
};

const defaultConfig = {
  apiTaskCpu: 512,
  batchTaskCpu: 1024,
  serviceTaskMemoryMiB: 8192,
  henkiloUiTaskCpu: 256,
  henkiloUiTaskMemoryMiB: 512,
  apiCapacity: { min: 2, max: 8 },
  batchCapacity: { min: 1, max: 1 },
  features: {
    vtj: true,
    henkiloUiCasLogout: false,
    "oppijanumerorekisteri.tasks.datantuonti.export.enabled": false,
    "oppijanumerorekisteri.tasks.datantuonti.import.enabled": false,
    "oppijanumerorekisteri.tasks.testidatantuonti.import.enabled": false,
    "oppijanumerorekisteri.tasks.henkilo-export.enabled": true,
    "oppijanumerorekisteri.tasks.koski-datantuonnin-muokkaus.enabled": false,
    "oppijanumerorekisteri.tasks.audit-cleanup.enabled": true,
  },
};

export function getEnvironment(): EnvironmentName {
  const env = process.env.ENV;
  if (!env) {
    throw new Error("ENV environment variable is not set");
  }
  if (!contains(environments, env)) {
    throw new Error(`Invalid environment name: ${env}`);
  }
  return env as EnvironmentName;
}

function contains(arr: readonly string[], value: string): boolean {
  return arr.includes(value);
}

export function getConfig(): Config {
  const env = getEnvironment();
  return { hahtuva, dev, qa, prod }[env];
}

export const hahtuva: Config = {
  ...defaultConfig,
  apiTaskCpu: 1024,
  oauthDomainName: "hahtuva.oppijanumerorekisteri.opintopolku.fi",
  tiedotuspalveluDomain: "hahtuva.tiedotuspalvelu.opintopolku.fi",
  opintopolkuHost: "hahtuvaopintopolku.fi",
  virkailijaHost: "virkailija.hahtuvaopintopolku.fi",
  apiCapacity: { min: 1, max: 2 },
  features: {
    ...defaultConfig.features,
    vtj: false,
    henkiloUiCasLogout: true,
    "oppijanumerorekisteri.tasks.datantuonti.export.enabled": true,
    "oppijanumerorekisteri.tasks.datantuonti.import.enabled": true,
    "oppijanumerorekisteri.tasks.testidatantuonti.import.enabled": true,
    "oppijanumerorekisteri.tasks.koski-datantuonnin-muokkaus.enabled": true,
  },
};

export const dev: Config = {
  ...defaultConfig,
  apiTaskCpu: 1024,
  oauthDomainName: "dev.oppijanumerorekisteri.opintopolku.fi",
  tiedotuspalveluDomain: "dev.tiedotuspalvelu.opintopolku.fi",
  opintopolkuHost: "untuvaopintopolku.fi",
  virkailijaHost: "virkailija.untuvaopintopolku.fi",
  apiCapacity: { min: 1, max: 2 },
  features: {
    ...defaultConfig.features,
    vtj: false,
    henkiloUiCasLogout: true,
    "oppijanumerorekisteri.tasks.datantuonti.export.enabled": true,
    "oppijanumerorekisteri.tasks.datantuonti.import.enabled": true,
    "oppijanumerorekisteri.tasks.testidatantuonti.import.enabled": true,
    "oppijanumerorekisteri.tasks.koski-datantuonnin-muokkaus.enabled": true,
  },
  lampiExport: {
    enabled: true,
    bucketName: "oph-lampi-dev",
  },
};

export const qa: Config = {
  ...defaultConfig,
  apiTaskCpu: 1024,
  oauthDomainName: "qa.oppijanumerorekisteri.opintopolku.fi",
  tiedotuspalveluDomain: "qa.tiedotuspalvelu.opintopolku.fi",
  opintopolkuHost: "testiopintopolku.fi",
  virkailijaHost: "virkailija.testiopintopolku.fi",
  apiCapacity: { min: 1, max: 2 },
  features: {
    ...defaultConfig.features,
    vtj: false,
    henkiloUiCasLogout: true,
    "oppijanumerorekisteri.tasks.datantuonti.export.enabled": true,
    "oppijanumerorekisteri.tasks.datantuonti.import.enabled": true,
    "oppijanumerorekisteri.tasks.testidatantuonti.import.enabled": true,
    "oppijanumerorekisteri.tasks.koski-datantuonnin-muokkaus.enabled": true,
  },
  lampiExport: {
    enabled: true,
    bucketName: "oph-lampi-qa",
  },
};

export const prod: Config = {
  ...defaultConfig,
  apiTaskCpu: 1024,
  batchTaskCpu: 1024,
  serviceTaskMemoryMiB: 8192,
  henkiloUiTaskCpu: 2048,
  henkiloUiTaskMemoryMiB: 5120,
  oauthDomainName: "prod.oppijanumerorekisteri.opintopolku.fi",
  tiedotuspalveluDomain: "prod.tiedotuspalvelu.opintopolku.fi",
  opintopolkuHost: "opintopolku.fi",
  virkailijaHost: "virkailija.opintopolku.fi",
  apiCapacity: { min: 2, max: 8 },
  features: {
    ...defaultConfig.features,
    henkiloUiCasLogout: true,
    "oppijanumerorekisteri.tasks.datantuonti.export.enabled": true,
  },
  lampiExport: {
    enabled: true,
    bucketName: "oph-lampi-prod",
  },
};
