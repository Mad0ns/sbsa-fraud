// TC-C01: velocity rule under concurrent requests (FR-05).
// TC-C02: the same reference sent concurrently is processed exactly once (FR-03).
//
//   k6 run perf/concurrency-test.js
//
// TC-C01: 20 virtual users each send ONE micro-transaction (R50) for the same account,
// all at the same moment and with the same timestamp. Processed one after another, the
// 1st to 4th are approved and the 5th to 20th are flagged: exactly 16 Flagged.
// If requests that run in parallel cannot see each other, fewer are flagged and the
// rule can be beaten by sending in parallel (defect D-05).
//
// TC-C02: 10 virtual users send the SAME reference at the same moment. Exactly one
// must be created (201); the other nine must be refused with 409, and none may fail with 500.
//
// Version 2 (test script fix T-01): k6 runs a script's top-level code once PER virtual
// user, so in version 1 every VU picked its own random time slot and run ID. The burst
// was then spread over 20 different dates and the "duplicate" references differed.
// The shared values are now created once in setup() and handed to every VU.
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import { postTransaction, randomPastSlot, runId, transaction } from './common.js';

const ACCOUNT = __ENV.ACCOUNT || '4155176955';

const flagged = new Counter('velocity_flagged');
const approved = new Counter('velocity_approved');
const dupCreated = new Counter('duplicate_created');
const dupRefused = new Counter('duplicate_refused_409');
const serverErrors = new Counter('server_errors');

export const options = {
  scenarios: {
    velocity_burst: {
      executor: 'per-vu-iterations',
      vus: 20,
      iterations: 1,
      exec: 'velocityBurst',
    },
    duplicate_burst: {
      executor: 'per-vu-iterations',
      vus: 10,
      iterations: 1,
      exec: 'duplicateBurst',
      startTime: '5s',
    },
  },
  thresholds: {
    velocity_flagged: ['count==16'],       // TC-C01
    velocity_approved: ['count==4'],       // TC-C01
    duplicate_created: ['count==1'],       // TC-C02
    duplicate_refused_409: ['count==9'],   // TC-C02
    server_errors: ['count==0'],
  },
};

// Runs ONCE before any virtual user starts; its return value is shared with all of them.
export function setup() {
  const run = runId();
  const slot = randomPastSlot().toISOString();
  console.log(`run ${run}: velocity burst on account ${ACCOUNT} at ${slot}; duplicate reference D${run}-SAME`);
  return { run, slot, sameRef: `D${run}-SAME` };
}

export function velocityBurst(data) {
  const ref = `V${data.run}-${String(__VU).padStart(3, '0')}`;
  const res = postTransaction(transaction(ref, ACCOUNT, new Date(data.slot), __VU, 50), { test: 'TC-C01' });
  if (res.status >= 500) serverErrors.add(1);
  check(res, { 'TC-C01 accepted (201)': (r) => r.status === 201 });
  if (res.status === 201) {
    if (res.json('decision') === 'Flagged') flagged.add(1);
    else approved.add(1);
  }
}

export function duplicateBurst(data) {
  const when = new Date(new Date(data.slot).getTime() + 3600 * 1000);
  const res = postTransaction(transaction(data.sameRef, '4171662963', when, __VU), { test: 'TC-C02' });
  if (res.status >= 500) serverErrors.add(1);
  if (res.status === 201) dupCreated.add(1);
  if (res.status === 409) dupRefused.add(1);
  check(res, { 'TC-C02 201 or 409': (r) => r.status === 201 || r.status === 409 });
}
