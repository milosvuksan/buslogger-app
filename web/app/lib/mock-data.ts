import type { PublicProfile } from "./types";

const weekdays = (values: number[]) => ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((label, index) => ({ label, value: values[index] }));

export const mockProfiles: PublicProfile[] = [
  {
    username: "losmi", displayName: "Miloš V.", bio: "Novi Sad transit enthusiast. Logging GSP buses one garage number at a time.", initials: "MV",
    totalLogs: 1284, uniqueBuses: 312, uniqueLines: 47, currentStreak: 18, repeatRatePercent: 76, busiestMonthLabel: "Jul 2026", busiestMonthCount: 146,
    topLines: [{ label: "7A", value: 114 }, { label: "4", value: 93 }, { label: "8", value: 78 }, { label: "9", value: 61 }, { label: "3", value: 53 }],
    topModels: [{ label: "Solaris Urbino 12", value: 186 }, { label: "Ikarbus IK-112", value: 153 }, { label: "Mercedes Citaro", value: 122 }, { label: "BMC Procity", value: 84 }],
    sizeBreakdown: [{ label: "Single", value: 889 }, { label: "Double", value: 395 }], weekdayActivity: weekdays([144, 172, 181, 196, 233, 205, 153]),
    monthlyActivity: ["Mar", "Apr", "May", "Jun", "Jul", "Aug"].map((label, i) => ({ label, value: [122, 165, 201, 188, 246, 214][i] })),
    recentLogs: [
      { id: "m1", garageNumber: "1247", lineNumber: "7A", lineTitle: "Railway Station – Liman", busModel: "Solaris Urbino 12", busSize: "Single", dateOfSighting: "2026-08-15" },
      { id: "m2", garageNumber: "857", lineNumber: "4", lineTitle: "Railway Station – Liman IV", busModel: "Ikarbus IK-112", busSize: "Single", dateOfSighting: "2026-08-14" },
      { id: "m3", garageNumber: "1132", lineNumber: "8", lineTitle: "Novo naselje – Centar", busModel: "Mercedes Citaro G", busSize: "Double", dateOfSighting: "2026-08-13" },
    ],
  },
  {
    username: "novisadtransit", displayName: "Ana N.", bio: "Routes, rolling stock, and everyday journeys across Novi Sad.", initials: "AN",
    totalLogs: 842, uniqueBuses: 229, uniqueLines: 31, currentStreak: 9, repeatRatePercent: 73, busiestMonthLabel: "Jun 2026", busiestMonthCount: 118,
    topLines: [{ label: "4", value: 89 }, { label: "11A", value: 72 }, { label: "2", value: 64 }, { label: "7B", value: 51 }], topModels: [{ label: "Ikarbus IK-112", value: 143 }, { label: "Solaris Urbino 12", value: 119 }, { label: "Neobus Citta", value: 77 }],
    sizeBreakdown: [{ label: "Single", value: 603 }, { label: "Double", value: 239 }], weekdayActivity: weekdays([94, 106, 121, 119, 151, 142, 109]), monthlyActivity: ["Mar", "Apr", "May", "Jun", "Jul", "Aug"].map((label, i) => ({ label, value: [91, 112, 136, 168, 149, 128][i] })),
    recentLogs: [{ id: "a1", garageNumber: "932", lineNumber: "11A", lineTitle: "Railway Station – Bolnica", busModel: "Neobus Citta", busSize: "Single", dateOfSighting: "2026-08-15" }],
  },
  {
    username: "busspotter021", displayName: "Luka P.", bio: "Mostly articulated buses, late evening services, and rare fleet finds.", initials: "LP",
    totalLogs: 617, uniqueBuses: 194, uniqueLines: 28, currentStreak: 6, repeatRatePercent: 69, busiestMonthLabel: "Jul 2026", busiestMonthCount: 97,
    topLines: [{ label: "9", value: 67 }, { label: "8", value: 62 }, { label: "5", value: 49 }, { label: "12", value: 37 }], topModels: [{ label: "Mercedes Citaro G", value: 108 }, { label: "Solaris Urbino 18", value: 96 }, { label: "BMC Procity", value: 63 }],
    sizeBreakdown: [{ label: "Single", value: 288 }, { label: "Double", value: 329 }], weekdayActivity: weekdays([72, 84, 88, 91, 104, 98, 80]), monthlyActivity: ["Mar", "Apr", "May", "Jun", "Jul", "Aug"].map((label, i) => ({ label, value: [68, 76, 89, 91, 117, 103][i] })),
    recentLogs: [{ id: "l1", garageNumber: "1164", lineNumber: "9", lineTitle: "Novo naselje – Petrovaradin", busModel: "Mercedes Citaro G", busSize: "Double", dateOfSighting: "2026-08-14" }],
  },
];
