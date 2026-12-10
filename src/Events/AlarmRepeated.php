<?php

namespace Techenby\Alarms\Events;

use Illuminate\Foundation\Events\Dispatchable;

class AlarmRepeated
{
    use Dispatchable;

    public function __construct(
        public string $id,
        public int $firesAt,
    ) {}
}
