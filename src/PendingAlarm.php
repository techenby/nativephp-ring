<?php

namespace Techenby\Alarms;

use DateTimeInterface;
use InvalidArgumentException;

class PendingAlarm
{
    protected ?string $title = null;

    protected string $stopLabel = 'Stop';

    protected ?string $repeatLabel = null;

    protected ?int $repeatSeconds = null;

    protected ?string $url = null;

    protected ?string $tint = null;

    public function __construct(
        protected Alarms $alarms,
        public readonly string $id,
        public readonly DateTimeInterface $firesAt,
    ) {}

    public function title(string $title): static
    {
        $this->title = $title;

        return $this;
    }

    /**
     * The label of the button that stops the alarm. Android always shows it;
     * iOS 26.1 and later draws its own Stop button and ignores the label.
     */
    public function stopButton(string $label): static
    {
        $this->stopLabel = $label;

        return $this;
    }

    /**
     * A second button that stops the alarm and rings it again after $seconds,
     * such as "+1 min" for a timer or "Snooze" for an alarm.
     */
    public function repeatButton(string $label, int $seconds): static
    {
        if ($seconds < 1) {
            throw new InvalidArgumentException('An alarm can only repeat after at least one second.');
        }

        $this->repeatLabel = $label;
        $this->repeatSeconds = $seconds;

        return $this;
    }

    /**
     * Open the app at this path, such as "/recipes/12/cook", when the alarm is stopped.
     */
    public function opens(string $url): static
    {
        $this->url = $url;

        return $this;
    }

    /**
     * The alarm's accent colour as a hex string, such as "#CC3F2F".
     */
    public function tint(string $hex): static
    {
        if (preg_match('/^#?[0-9a-fA-F]{6}$/', $hex) !== 1) {
            throw new InvalidArgumentException("[{$hex}] is not a six-digit hex colour.");
        }

        $this->tint = '#'.ltrim(strtoupper($hex), '#');

        return $this;
    }

    /**
     * Hand the alarm to the operating system. Returns false when the device
     * can't ring it (no AlarmKit, alarms not allowed, or not on a device), so
     * the app can fall back to a notification.
     */
    public function schedule(): bool
    {
        return $this->alarms->send($this);
    }

    /**
     * @return array{id: string, firesAt: int, title: string, stopLabel: string, repeatLabel: string|null, repeatSeconds: int|null, url: string|null, tint: string|null}
     */
    public function toArray(): array
    {
        return [
            'id' => $this->id,
            'firesAt' => $this->firesAt->getTimestamp(),
            'title' => $this->title ?? config('app.name', 'Alarm'),
            'stopLabel' => $this->stopLabel,
            'repeatLabel' => $this->repeatLabel,
            'repeatSeconds' => $this->repeatSeconds,
            'url' => $this->url,
            'tint' => $this->tint,
        ];
    }
}
