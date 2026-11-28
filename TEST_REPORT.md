# Unit and Integration Test Report

**Project:** LogiFleet
**Run date:** 2026-11-29
**Overall result:** PASS

## Summary

The complete backend Maven test suite passed with **20 tests**, **0 failures**, **0 errors**, and **0 skipped**.

Command:

```powershell
.\mvnw.cmd test
```

| Test type | Count | Result |
|---|---:|---|
| Unit tests | 7 | Passed |
| Integration-oriented tests | 13 | Passed |
| **Total** | **20** | **Passed** |

## Unit test coverage

- Auth controller: 5 tests
- Trip controller: 2 tests

## Integration-oriented coverage

- Auth role management and account deletion: 3 tests
- Vehicle authorization: 3 tests
- Trip workflow: 6 tests
- Gateway load balancing: 1 test

The trip workflow tests mock the vehicle and maintenance clients; they verify workflow behavior without requiring those services to be running.

## Load-balancing check

[GatewayLoadBalancingIntegrationTest.java](./api-gateway/src/test/java/com/logifleet/gateway/GatewayLoadBalancingIntegrationTest.java) starts the Gateway on a random local port and routes requests through its configured `lb://auth-service` route. Two local HTTP stub instances are registered with Spring’s simple discovery client. Requests were confirmed to reach both instances.

This verifies the Gateway route and Spring Cloud LoadBalancer behavior with multiple discovered instances. It does **not** verify live Eureka registration, actual service instances, or a deployed multi-instance environment. A live Eureka check remains outstanding.

## Scope and limitations

- This report covers backend automated tests; frontend tests are not included.
- Live service and Eureka behavior was not tested because the application services were not running during the check.
- `git diff --check` completed successfully.
