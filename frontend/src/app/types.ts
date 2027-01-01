export interface NavItem {
  href: string;
  label: string;
  group: string;
  icon: string;
  current: boolean;
}

export interface ShellUser {
  name: string;
  role: string;
  initial: string;
  deskPath: string;
  deskLabel: string;
}

export interface ShellData {
  page: string;
  section: string;
  title: string;
  subtitle: string | null;
  judgedActive: boolean;
  canOrganise: boolean;
  isAdmin: boolean;
  hasTeam: boolean;
  hasAnnouncements: boolean;
  announcementCount: number;
  loginHref: string;
  csrf: string;
  user: ShellUser | null;
  nav: NavItem[];
}

export interface MetricItem {
  label: string;
  value: number;
  icon: 'participants' | 'teams' | 'checked' | 'projects' | 'registered' | 'award' | 'reviews';
  tone?: 'violet' | 'blue' | 'mint' | 'orange';
}

export interface HomeBannerLink {
  label: string;
  href: string;
  download?: boolean;
  variant?: 'primary' | 'secondary';
}

export interface HomeBanner {
  kind: 'featured' | 'judged' | 'welcome';
  title: string;
  status: string;
  open: boolean;
  description?: string | null;
  date?: string | null;
  team?: string | null;
  venue?: string | null;
  cover?: string | null;
  links: HomeBannerLink[];
}

export interface HomeEvent {
  href: string;
  title: string;
  category: string;
  venue: string;
  day: string;
  month: string;
  time: string;
  cover?: string | null;
}

export interface ActivityDay {
  date: string;
  registrations: number;
  checkins: number;
  submissions: number;
}

export interface HomeData {
  activity?: ActivityDay[];
  competition?: string;
  banner: HomeBanner | null;
  metrics: MetricItem[] | null;
  summary: string | null;
  tracks: string[];
  secondaryCompetition: {
    title: string;
    deadline: string;
    open: boolean;
    published: boolean;
  } | null;
  events: HomeEvent[];
  canCreateEvent: boolean;
}

export interface CampusEventItem {
  href: string;
  slug: string;
  title: string;
  category: string;
  date: string;
  venue: string;
  cover?: string | null;
}

export interface TimelineStep {
  state: 'done' | 'current' | '';
  label: string;
  detail: string;
  badge: string;
}

export interface ScheduleSession {
  title: string;
  kind: string;
  time: string;
  location: string;
  description: string;
}

export interface NoticeItem {
  category: string;
  title: string;
  body: string;
  posted: string;
}

export interface HackathonData {
  title: string;
  status: string;
  open: boolean;
  published: boolean;
  description: string;
  tracks: string[];
  deadlineMs: number;
  deadlineText: string;
  venue: string;
  rubricText: string;
  eligibility: string[];
  teamSizeText: string;
  cover?: string | null;
  brochureHref?: string | null;
  primaryAction: HomeBannerLink;
  secondaryActions: HomeBannerLink[];
  metrics: MetricItem[];
  timeline: TimelineStep[];
  sessions: ScheduleSession[];
  notices: NoticeItem[];
}

export interface LeaderboardRow {
  rank: number;
  teamId: number;
  team: string;
  title: string;
  award: string | null;
  score: number | null;
  scoreText: string;
  reviews: number;
}

export interface LeaderboardData {
  published: boolean;
  panel: number;
  tieBreakText: string;
  subtitle: string;
  rows: LeaderboardRow[];
}
