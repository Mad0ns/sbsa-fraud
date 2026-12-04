// Shared helpers for the k6 scripts (WM04 non-functional tests).
import http from 'k6/http';

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

// 40 seeded accounts from Liquibase changeset 006 (the same list as latency-test.ps1).
export const ACCOUNTS = [
  '4128728463', '4141227216', '4147338124', '4155176955', '4171662963', '4119335534', '4161019678',
  '4196977837', '4195899313', '4114308421', '4163100814', '4188320463', '4130514014', '4181016525',
  '4149392920', '4178139880', '4131682744', '4151273847', '4181498611', '4182383095', '4126240908',
  '4119528530', '4175151231', '4173481353', '4117270733', '4181979055', '4169476001', '4141726318',
  '4132097220', '4184593961', '4118181586', '4120752378', '4186460539', '4152462441', '4171367643',
  '4138609087', '4182909480', '4128024248', '4156020613', '4147135391',
];

const CHANNELS = ['ATM', 'Branch', 'Mobile App', 'Online Banking', 'POS Terminal'];
const TYPES = ['ATM Withdrawal', 'Cash Deposit', 'Debit Order', 'EFT Payment', 'POS Purchase'];
const CITIES = ['Bloemfontein', 'Cape Town', 'Durban', 'Johannesburg', 'Polokwane', 'Pretoria'];

// Short id for this run, so transaction references never repeat between runs.
export function runId() {
  return (Date.now() % 1e8).toString(36);
}

// A random minute between 2001 and 2010: the seed data is dated 2025, so test data
// never shares a velocity window with the seed data or with an earlier run.
export function randomPastSlot() {
  const start = Date.UTC(2001, 0, 1);
  const tenYears = 10 * 365 * 24 * 60 * 60 * 1000;
  return new Date(start + Math.floor(Math.random() * tenYears / 60000) * 60000);
}

export function pick(list, i) {
  return list[i % list.length];
}

// Builds a realistic transaction. Amounts are above R100 unless `amount` is given,
// so load tests measure normal traffic rather than tripping the velocity rule.
export function transaction(ref, account, timestamp, i, amount) {
  return JSON.stringify({
    transactionRef: ref,
    accountNumber: account,
    amount: amount !== undefined ? amount : 150 + (i % 4850),
    channel: pick(CHANNELS, i),
    transactionType: pick(TYPES, i),
    city: pick(CITIES, i),
    timestamp: timestamp.toISOString(),
  });
}

export function postTransaction(body, tags) {
  return http.post(`${BASE_URL}/api/transactions`, body, {
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    tags: tags || {},
  });
}
