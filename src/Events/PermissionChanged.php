<?php

namespace Techenby\Ring\Events;

use Illuminate\Foundation\Events\Dispatchable;

class PermissionChanged
{
    use Dispatchable;

    public function __construct(
        public string $authorization,
    ) {}
}
