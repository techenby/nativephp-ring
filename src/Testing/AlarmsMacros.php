<?php

namespace Techenby\Alarms\Testing;

use Native\Mobile\Testing\FakeBridge;
use PHPUnit\Framework\Assert;

/**
 * Test helpers on NativePHP's FakeBridge, so app tests read in alarm terms:
 *
 *     Native::fakeBridge()->allowAlarms();
 *     Native::test(TimerScreen::class)->tap('Start')
 *         ->assertAlarmScheduled(fn (array $alarm) => $alarm['id'] === 'pasta');
 */
class AlarmsMacros
{
    public static function register(): void
    {
        FakeBridge::macro('allowAlarms', function (bool $allowed = true) {
            return $this
                ->respondTo('Alarms.Status', [
                    'supported' => true,
                    'authorization' => $allowed ? 'authorized' : 'denied',
                    'exact' => true,
                    'fullScreen' => true,
                ])
                ->respondTo('Alarms.Schedule', ['scheduled' => $allowed]);
        });

        FakeBridge::macro('withScheduledAlarms', function (array $alarms) {
            return $this->respondTo('Alarms.Scheduled', ['alarms' => $alarms]);
        });

        FakeBridge::macro('assertAlarmScheduled', function (?callable $filter = null) {
            return $this->assertCalled('Alarms.Schedule', $filter);
        });

        FakeBridge::macro('assertNoAlarmsScheduled', function () {
            return $this->assertNotCalled('Alarms.Schedule');
        });

        FakeBridge::macro('assertAlarmCancelled', function (?string $id = null) {
            if ($id === null) {
                Assert::assertNotEmpty(
                    [...$this->callsTo('Alarms.Cancel'), ...$this->callsTo('Alarms.CancelAll')],
                    'Expected an alarm to be cancelled, but none was.'
                );

                return $this;
            }

            $ids = array_map(fn (array $call) => $call['params']['id'] ?? null, $this->callsTo('Alarms.Cancel'));

            Assert::assertContains($id, $ids, "Expected alarm [{$id}] to be cancelled.");

            return $this;
        });
    }
}
