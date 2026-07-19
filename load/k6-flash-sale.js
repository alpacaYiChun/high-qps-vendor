import http from 'k6/http';
import exec from 'k6/execution';
import {check} from 'k6';

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';
const productId = __ENV.PRODUCT_ID || '1001';
const requestRate = Number(__ENV.REQUEST_RATE || '5000');

http.setResponseCallback(http.expectedStatuses(202, 409, 429, 503));

export const options = {
  scenarios: {
    purchaseBurst: {
      executor: 'constant-arrival-rate',
      rate: requestRate,
      timeUnit: '1s',
      duration: __ENV.DURATION || '30s',
      preAllocatedVUs: Number(__ENV.PRE_ALLOCATED_VUS || '1000'),
      maxVUs: Number(__ENV.MAX_VUS || '10000'),
    },
  },
  thresholds: {
    http_req_duration: ['p(95)<250', 'p(99)<750'],
    http_req_failed: ['rate<0.02'],
    checks: ['rate>0.99'],
  },
};

export default function () {
  const logicalRequest = `${exec.vu.idInTest}-${exec.scenario.iterationInTest}`;
  const response = http.post(`${baseUrl}/api/v1/products/${productId}/purchase`, null, {
    headers: {
      'X-User-Id': `load-user-${logicalRequest}`,
      'Idempotency-Key': `load-request-${logicalRequest}`,
    },
    tags: {operation: 'reserve'},
  });

  check(response, {
    'bounded outcome': (result) => [202, 409, 429, 503].includes(result.status),
  });
}
