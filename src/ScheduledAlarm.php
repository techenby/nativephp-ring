<?php

namespace Techenby\Alarms;

use Carbon\CarbonImmutable;

final readonly class ScheduledAlarm
{
    public function __construct(
        public string $id,
        public string $title,
        public CarbonImmutable $firesAt,
        public bool $ringing = false,
        public ?string $url = null,
    ) {}

    /**
     * @param  array<string, mixed>  $data
     */
    public static function fromArray(array $data): self
    {
        return new self(
            id: (string) $data['id'],
            title: (string) ($data['title'] ?? ''),
            firesAt: CarbonImmutable::createFromTimestamp((int) ($data['firesAt'] ?? 0)),
            ringing: ($data['ringing'] ?? false) === true,
            url: isset($data['url']) ? (string) $data['url'] : null,
        );
    }
}
