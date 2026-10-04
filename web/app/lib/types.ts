export type Point = { label: string; value: number };

export type RecentLog = {
  id: string;
  garageNumber: string;
  lineNumber: string;
  lineTitle: string;
  busModel: string;
  busSize: string;
  dateOfSighting: string;
};

export type PeriodSummary = { logs: number; uniqueBuses: number; uniqueLines: number; activeSpotters: number };
export type Periods = { today: PeriodSummary; week: PeriodSummary; month: PeriodSummary; all: PeriodSummary };

export type PublicProfile = {
  username: string;
  displayName: string;
  bio: string;
  initials: string;
  totalLogs: number;
  uniqueBuses: number;
  uniqueLines: number;
  currentStreak: number;
  repeatRatePercent: number;
  busiestMonthLabel: string;
  busiestMonthCount: number;
  topLines: Point[];
  topModels: Point[];
  sizeBreakdown: Point[];
  weekdayActivity: Point[];
  monthlyActivity: Point[];
  recentLogs: RecentLog[];
};

export type Session = { token: string; record: { id: string; email: string; display_name?: string; username?: string; is_public?: boolean } };
