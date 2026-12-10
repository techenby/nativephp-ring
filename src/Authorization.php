<?php

namespace Techenby\Ring;

enum Authorization: string
{
    case Authorized = 'authorized';
    case Denied = 'denied';
    case NotDetermined = 'notDetermined';
}
