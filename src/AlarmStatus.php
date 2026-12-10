<?php

namespace Techenby\Alarms;

final readonly class AlarmStatus
{
    public function __construct(
        public bool $supported,
        public Authorization $authorization,
        public bool $exact = true,
        public bool $fullScreen = true,
    ) {}

    /**
     * @param  array<string, mixed>  $data
     */
    public static function fromArray(array $data): self
    {
        return new self(
            supported: ($data['supported'] ?? false) === true,
            authorization: Authorization::tryFrom((string) ($data['authorization'] ?? '')) ?? Authorization::Denied,
            exact: ($data['exact'] ?? true) === true,
            fullScreen: ($data['fullScreen'] ?? true) === true,
        );
    }

    public static function unsupported(): self
    {
        return new self(supported: false, authorization: Authorization::Denied, exact: false, fullScreen: false);
    }

    public function canRing(): bool
    {
        return $this->supported && $this->authorization !== Authorization::Denied;
    }
}
