// GPS device activation data for the object dialog: tracker families, the Traccar protocol they
// use, and the usual SMS commands that point them at this server. Command formats follow the
// manufacturers' public manuals; models differ, so the dialog asks users to check their manual.

const apnSuffix = (separator, { apnUser, apnPassword }) =>
  apnUser ? `${separator}${apnUser}${separator}${apnPassword || ''}` : '';

const isIp = (host) => /^\d{1,3}(\.\d{1,3}){3}$/.test(host);

const cobanCommands = (values) =>
  [
    values.apn && `apn123456 ${values.apn}`,
    values.apnUser && `apnuser123456 ${values.apnUser}`,
    values.apnPassword && `apnpasswd123456 ${values.apnPassword}`,
    `adminip123456 ${values.host} ${values.port}`,
    'gprs123456',
  ].filter(Boolean);

export const manufacturers = [
  { id: 'aplicom', label: 'Aplicom (A1, A9, C-series)', protocol: 'aplicom' },
  { id: 'arknav', label: 'Arknav (RX-9, R-9W, AT-5000)', protocol: 'arknav' },
  { id: 'arnavi', label: 'Arnavi (Arnavi 3, Arnavi 4)', protocol: 'arnavi' },
  { id: 'astra', label: 'Astra Telematics (AT-200, AT-240)', protocol: 'astra' },
  { id: 'atrack', label: 'Atrack (AK11, AX7, AX11)', protocol: 'atrack' },
  { id: 'bce', label: 'BCE (FM-500 series)', protocol: 'bce' },
  { id: 'calamp', label: 'CalAmp (LMU, TTU series)', protocol: 'calamp' },
  { id: 'castel', label: 'Castel / Sinocastel (CC830, IDD-213)', protocol: 'castel' },
  {
    id: 'coban',
    label: 'Coban (TK103A/B, GPS103, GPS303, GPS306)',
    protocol: 'gps103',
    commands: cobanCommands,
  },
  {
    id: 'concox',
    label: 'Concox / Jimi IoT (GT06N, GT800, WeTrack2, JM-VL01, VL103, X3)',
    protocol: 'gt06',
    commands: (values) =>
      [
        values.apn && `APN,${values.apn}${apnSuffix(',', values)}#`,
        `SERVER,${isIp(values.host) ? 0 : 1},${values.host},${values.port},0#`,
      ].filter(Boolean),
  },
  { id: 'eelink', label: 'Eelink (TK116, TK119, GPT26)', protocol: 'eelink' },
  { id: 'fifotrack', label: 'Fifotrack (A300, A600, Q1)', protocol: 'fifotrack' },
  {
    id: 'galileosky',
    label: 'Galileosky (7.0, 10, Base Block)',
    protocol: 'galileo',
    commands: (values) =>
      [
        values.apn && `APN ${values.apn},${values.apnUser || ''},${values.apnPassword || ''}`,
        `serverip ${values.host},${values.port}`,
      ].filter(Boolean),
  },
  { id: 'gator', label: 'Gator (M508, M528)', protocol: 'gator' },
  { id: 'gosafe', label: 'GoSafe (G1S, G3A, G6S, G797)', protocol: 'gosafe' },
  { id: 'jointech', label: 'Jointech (JT600, JT701)', protocol: 'jt600' },
  {
    id: 'jt808',
    label: 'JT/T 808 trackers and dash cams (Jimi JC400/JC450, Howen, Streamax)',
    protocol: 'jt808',
  },
  { id: 'meiligao', label: 'Meiligao (VT300, VT310, VT400)', protocol: 'meiligao' },
  {
    id: 'meitrack',
    label: 'Meitrack (T333, T366, MVT380, P88L)',
    protocol: 'meitrack',
    commands: (values) => [
      `0000,A21,1,${values.host},${values.port},${values.apn || ''},${values.apnUser || ''},${
        values.apnPassword || ''
      }`,
    ],
  },
  { id: 'minifinder', label: 'MiniFinder (Pico, Atto)', protocol: 'minifinder' },
  { id: 'pretrace', label: 'Pretrace (TC55, TC85)', protocol: 'pretrace' },
  { id: 'queclink', label: 'Queclink (GV300, GV55, GL300, GV500)', protocol: 'gl200' },
  { id: 'ruptela', label: 'Ruptela (FM-Eco4, FM-Pro4, HCV5, LCV5)', protocol: 'ruptela' },
  {
    id: 'sinotrack',
    label: 'Sinotrack (ST-901, ST-902, ST-906)',
    protocol: 'h02',
    commands: (values) =>
      [
        values.apn && `8030000 ${values.apn}${apnSuffix(' ', values)}`,
        `8040000 ${values.host} ${values.port}`,
      ].filter(Boolean),
  },
  { id: 'skypatrol', label: 'Skypatrol (TT8750, TT9500)', protocol: 'skypatrol' },
  { id: 'startek', label: 'Startek (FMS, PT60)', protocol: 'startek' },
  { id: 'suntech', label: 'Suntech (ST300, ST340, ST4300)', protocol: 'suntech' },
  {
    id: 'teltonika',
    label: 'Teltonika (FMB, FMC, FMM, FMT, FMU series)',
    protocol: 'teltonika',
    commands: (values) => [
      `  setparam 2001:${values.apn || ''};2002:${values.apnUser || ''};2003:${
        values.apnPassword || ''
      };2004:${values.host};2005:${values.port};2006:0`,
    ],
  },
  {
    id: 'tk103',
    label: 'TK103 compatible (generic TK103 / TK102 trackers)',
    protocol: 'tk103',
    commands: cobanCommands,
  },
  { id: 'topflytech', label: 'Topflytech (T8803, T8806, TLW1)', protocol: 't800x' },
  { id: 'totem', label: 'Totem (AT05, AT07, AT09)', protocol: 'totem' },
  { id: 'tramigo', label: 'Tramigo (T23, FCT-NX)', protocol: 'tramigo' },
  { id: 'tytan', label: 'Digital Systems Tytan (DS520, DS540)', protocol: 'tytan' },
  { id: 'ulbotech', label: 'Ulbotech (T301, T361, T373)', protocol: 'ulbotech' },
  {
    id: 'watch',
    label: 'Smart watches and kid trackers (Q50, Q90, 4G watches)',
    protocol: 'watch',
    commands: (values) => [`pw,123456,ip,${values.host},${values.port}#`],
  },
  { id: 'xexun', label: 'Xexun (TK103-2, XT009, XT107)', protocol: 'xexun' },
  { id: 'xirgo', label: 'Xirgo (XT series)', protocol: 'xirgo' },
  { id: 'other', label: 'Other (choose the protocol)', protocol: null },
];

// Mobile data settings of common SIM providers. Users can edit the fields after choosing.
export const apnPresets = [
  { id: 'in-jio', label: 'IN - Jio', apn: 'jionet' },
  { id: 'in-airtel', label: 'IN - Airtel', apn: 'airtelgprs.com' },
  { id: 'in-vi', label: 'IN - Vi (Vodafone Idea)', apn: 'www' },
  { id: 'in-bsnl', label: 'IN - BSNL', apn: 'bsnlnet' },
  { id: 'in-mtnl-delhi', label: 'IN - MTNL Delhi', apn: 'mtnl.net' },
  { id: 'in-mtnl-mumbai', label: 'IN - MTNL Mumbai', apn: 'gprsmtnlmum' },
  { id: 'ae-etisalat', label: 'AE - Etisalat (e&)', apn: 'etisalat.ae' },
  { id: 'ae-du', label: 'AE - du', apn: 'du' },
  { id: 'bd-gp', label: 'BD - Grameenphone', apn: 'gpinternet' },
  { id: 'id-telkomsel', label: 'ID - Telkomsel', apn: 'internet' },
  { id: 'lk-dialog', label: 'LK - Dialog', apn: 'dialogbb' },
  { id: 'np-ntc', label: 'NP - Nepal Telecom', apn: 'ntnet' },
  { id: 'sa-stc', label: 'SA - STC', apn: 'jawalnet.com.sa' },
  { id: 'us-tmobile', label: 'US - T-Mobile', apn: 'fast.t-mobile.com' },
  { id: 'us-verizon', label: 'US - Verizon', apn: 'vzwinternet' },
  { id: 'iot-1nce', label: 'IoT - 1NCE', apn: 'iot.1nce.net' },
  { id: 'iot-hologram', label: 'IoT - Hologram', apn: 'hologram' },
  { id: 'iot-emnify', label: 'IoT - emnify', apn: 'em' },
  { id: 'iot-thingsmobile', label: 'IoT - Things Mobile', apn: 'TM' },
];

export const buildActivationCommands = (manufacturer, values) =>
  manufacturer?.commands && values.port ? manufacturer.commands(values) : [];
