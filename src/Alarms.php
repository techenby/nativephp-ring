<?php

namespace Techenby\Alarms;

use Carbon\CarbonImmutable;
use DateTimeInterface;
use InvalidArgumentException;

class Alarms
{
    /**
     * An alarm that rings $seconds from now.
     */
    public function timer(string $id, int $seconds): PendingAlarm
    {
        if ($seconds < 1) {
            throw new InvalidArgumentException('A timer must run for at least one second.');
        }

        return new PendingAlarm($this, $id, CarbonImmutable::now()->addSeconds($seconds));
    }

    /**
     * An alarm that rings at a date and time.
     */
    public function at(string $id, DateTimeInterface $time): PendingAlarm
    {
        return new PendingAlarm($this, $id, CarbonImmutable::instance($time));
    }

    public function status(): AlarmStatus
    {
        $result = $this->call('Alarms.Status');

        return $result === null ? AlarmStatus::unsupported() : AlarmStatus::fromArray($result);
    }

    /**
     * Ask the user to allow alarms. The answer arrives as a PermissionChanged
     * event. Scheduling an alarm on iOS asks too, if the user hasn't answered.
     */
    public function requestPermission(): void
    {
        $this->call('Alarms.RequestPermission');
    }

    public function cancel(string $id): void
    {
        $this->call('Alarms.Cancel', ['id' => $id]);
    }

    public function cancelAll(): void
    {
        $this->call('Alarms.CancelAll');
    }

    /**
     * @return list<ScheduledAlarm>
     */
    public function scheduled(): array
    {
        $alarms = $this->call('Alarms.Scheduled')['alarms'] ?? [];

        return array_values(array_map(
            fn (array $alarm): ScheduledAlarm => ScheduledAlarm::fromArray($alarm),
            array_filter($alarms, fn (mixed $alarm): bool => is_array($alarm) && isset($alarm['id'])),
        ));
    }

    public function send(PendingAlarm $alarm): bool
    {
        return ($this->call('Alarms.Schedule', $alarm->toArray())['scheduled'] ?? false) === true;
    }

    /**
     * @param  array<string, mixed>  $parameters
     * @return array<string, mixed>|null
     */
    protected function call(string $method, array $parameters = []): ?array
    {
        if (! function_exists('nativephp_call')) {
            return null;
        }

        if (function_exists('nativephp_can') && ! nativephp_can($method)) {
            return null;
        }

        $result = json_decode((string) nativephp_call($method, json_encode((object) $parameters)), true);

        if (! is_array($result) || ($result['status'] ?? null) === 'error') {
            return null;
        }

        return $result;
    }
}
