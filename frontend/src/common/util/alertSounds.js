import alarm from '../../resources/alarm.mp3';

// Notification sounds of alerts (Notifications tab of the alert dialog).

export const alertSounds = [
  { value: 'hint', label: 'hint' },
  { value: 'beepbeep', label: 'beepbeep' },
  { value: 'alarm', label: 'alarm' },
];

let audioContext;
let alarmAudio;

const getContext = () => {
  const AudioContext = window.AudioContext || window.webkitAudioContext;
  if (!AudioContext) {
    return null;
  }
  if (!audioContext) {
    audioContext = new AudioContext();
  }
  if (audioContext.state === 'suspended') {
    audioContext.resume();
  }
  return audioContext;
};

const tone = (context, frequency, start, length, volume, type = 'sine') => {
  const oscillator = context.createOscillator();
  const gain = context.createGain();
  oscillator.type = type;
  oscillator.frequency.value = frequency;
  gain.gain.setValueAtTime(0.0001, start);
  gain.gain.exponentialRampToValueAtTime(volume, start + 0.02);
  gain.gain.exponentialRampToValueAtTime(0.0001, start + length);
  oscillator.connect(gain).connect(context.destination);
  oscillator.start(start);
  oscillator.stop(start + length + 0.05);
};

export const playAlertSound = (sound) => {
  if (sound === 'alarm') {
    if (!alarmAudio) {
      alarmAudio = new Audio(alarm);
    }
    alarmAudio.currentTime = 0;
    alarmAudio.play().catch(() => {});
    return;
  }
  const context = getContext();
  if (!context) {
    return;
  }
  const now = context.currentTime;
  if (sound === 'beepbeep') {
    tone(context, 880, now, 0.14, 0.12, 'square');
    tone(context, 880, now + 0.24, 0.14, 0.12, 'square');
  } else {
    tone(context, 660, now, 0.22, 0.25);
    tone(context, 990, now + 0.12, 0.32, 0.25);
  }
};
