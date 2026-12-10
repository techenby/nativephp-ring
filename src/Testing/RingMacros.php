<?php

namespace Techenby\Ring\Testing;

use Native\Mobile\Testing\FakeBridge;
use PHPUnit\Framework\Assert;

/**
 * Test helpers on NativePHP's FakeBridge, so app tests read in alarm terms:
 *
 *     Native::fakeBridge()->allowAlarms();
 *     Native::test(TimerScreen::class)->tap('Start')
 *         ->assertAlarmScheduled(fn (array $alarm) => $alarm['id'] === 'pasta');
 */
class RingMacros
{
    public static function register(): void
    {
        FakeBridge::macro('allowAlarms', function (bool $allowed = true) {
            return $this
                ->respondTo('Ring.Status', [
                    'supported' => true,
                    'authorization' => $allowed ? 'authorized' : 'denied',
                    'exact' => true,
                    'fullScreen' => true,
                ])
                ->respondTo('Ring.Schedule', ['scheduled' => $allowed]);
        });

        FakeBridge::macro('withScheduledAlarms', function (array $alarms) {
            return $this->respondTo('Ring.Scheduled', ['alarms' => $alarms]);
        });

        FakeBridge::macro('assertAlarmScheduled', function (?callable $filter = null) {
            return $this->assertCalled('Ring.Schedule', $filter);
        });

        FakeBridge::macro('assertNoAlarmsScheduled', function () {
            return $this->assertNotCalled('Ring.Schedule');
        });

        FakeBridge::macro('assertAlarmCancelled', function (?string $id = null) {
            if ($id === null) {
                Assert::assertNotEmpty(
                    [...$this->callsTo('Ring.Cancel'), ...$this->callsTo('Ring.CancelAll')],
                    'Expected an alarm to be cancelled, but none was.'
                );

                return $this;
            }

            $ids = array_map(fn (array $call) => $call['params']['id'] ?? null, $this->callsTo('Ring.Cancel'));

            Assert::assertContains($id, $ids, "Expected alarm [{$id}] to be cancelled.");

            return $this;
        });
    }
}
