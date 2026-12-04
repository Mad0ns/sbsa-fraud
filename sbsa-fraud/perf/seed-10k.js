// TC-P01: loads 10,000 transactions, the data volume NFR-01 is measured against.
//
//   k6 run perf/seed-10k.js
//
// Run it once before load-test.js. 20 virtual users share 10,000 requests; with the
// 1,000 WM02 seed rows, the Transaction table then holds about 11,000 rows.
import { check } from 'k6';
import exec from 'k6/execution';
import { ACCOUNTS, postTransaction, randomPastSlot, runId, transaction } from './common.js';

const RUN = runId();
// One slot per run; each transaction is 7 seconds apart, so the 10,000 span about 19 hours.
const SLOT = randomPastSlot();

export const options = {
  scenarios: {
    seed: {
      executor: 'shared-iterations',
      vus: 20,
      iterations: 10000,
      maxDuration: '15m',
    },
  },
  thresholds: {
    // Seeding must not fail: every request should be accepted.
    checks: ['rate==1.0'],
  },
};

export default function () {
  const i = exec.scenario.iterationInTest;
  const ref = `K${RUN}-${String(i).padStart(5, '0')}`;
  const when = new Date(SLOT.getTime() + i * 7000);
  const res = postTransaction(transaction(ref, ACCOUNTS[i % ACCOUNTS.length], when, i));
  check(res, { 'seeded (201)': (r) => r.status === 201 });
}
