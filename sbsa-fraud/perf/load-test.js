// TC-P02 (normal load) and TC-P03 (peak load): NFR-01, fraud decision in 200 ms or
// less at the 95th percentile, with 10,000 transactions loaded (run seed-10k.js first).
//
//   k6 run perf/load-test.js                      normal load: 20 virtual users, 3 minutes
//   k6 run -e PROFILE=peak perf/load-test.js      peak load: ramps to 50 virtual users
//
// HTML report (k6 v0.49 or later), in PowerShell:
//   $env:K6_WEB_DASHBOARD="true"; $env:K6_WEB_DASHBOARD_EXPORT="perf/results/load-report.html"
//   k6 run --summary-export=perf/results/load-summary.json perf/load-test.js
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Trend } from 'k6/metrics';
import { ACCOUNTS, postTransaction, randomPastSlot, runId, transaction } from './common.js';

// processingMs from each response: time spent inside the service (the NFR-01 measure).
const processingMs = new Trend('processing_ms', true);
const serverErrors = new Counter('server_errors');

const PROFILES = {
  normal: [
    { duration: '30s', target: 20 },
    { duration: '2m', target: 20 },
    { duration: '30s', target: 0 },
  ],
  peak: [
    { duration: '30s', target: 20 },
    { duration: '1m', target: 20 },
    { duration: '30s', target: 50 },
    { duration: '1m', target: 50 },
    { duration: '30s', target: 0 },
  ],
};
const PROFILE = __ENV.PROFILE || 'normal';

const RUN = runId();
const SLOT = randomPastSlot();

export const options = {
  scenarios: {
    load: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: PROFILES[PROFILE],
      gracefulRampDown: '10s',
    },
  },
  thresholds: {
    processing_ms: ['p(95)<200'],          // NFR-01: service time p95 at most 200 ms
    http_req_duration: ['p(95)<500'],      // round trip on a developer laptop
    http_req_failed: ['rate<0.01'],        // fewer than 1% failed requests
    server_errors: ['count==0'],           // no HTTP 500s at all
    checks: ['rate>0.99'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  const i = exec.scenario.iterationInTest;
  const ref = `P${RUN}-${String(i).padStart(6, '0')}`;
  const when = new Date(SLOT.getTime() + i * 3000);
  const res = postTransaction(transaction(ref, ACCOUNTS[i % ACCOUNTS.length], when, i));

  if (res.status >= 500) {
    serverErrors.add(1);
  }
  const ok = check(res, {
    'status is 201': (r) => r.status === 201,
    'has a decision': (r) => r.status === 201 && r.json('decision') !== undefined,
  });
  if (ok) {
    processingMs.add(res.json('processingMs'));
  }
  sleep(0.1);   // a channel sends its next transaction shortly after the last
}
