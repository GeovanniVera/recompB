/** API contracts mirrored from the Spring Boot backend. */

export interface Targets {
  tmb: number;
  tdee: number;
  targetKcal: number;
  minGreenKcal: number;
  maxGreenKcal: number;
  proteinGrams: number;
  minGreenProtein: number;
  carbsGrams: number;
  fatGrams: number;
  waterRestMl: number;
  waterGymMl: number;
}

export interface Macros {
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
}

export interface MealEntry {
  id: number;
  entryName: string;
  foodItemId: number | null;
  grams: number | null;
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
  isOffPlan: boolean;
  loggedTime: string | null;
}

export interface DailySummary {
  date: string;
  isGymDay: boolean;
  waterMl: number;
  waterTargetMl: number;
  targets: Targets;
  consumed: Macros;
  remaining: Macros;
  missingToTmb: number;
  inGreenMargin: boolean;
  cleanEatingPct: number;
  entries: MealEntry[];
}

export interface FoodItem {
  id: number;
  userId: number | null;
  name: string;
  stateTag: string;
  kcalPer100g: number;
  proteinPer100g: number;
  carbsPer100g: number;
  fatPer100g: number;
  quickGrams: number[];
  createdAt: string;
}

export interface CreateFoodItem {
  name: string;
  stateTag: string;
  kcalPer100g: number;
  proteinPer100g: number;
  carbsPer100g: number;
  fatPer100g: number;
  quickGrams?: number[];
}

export interface QuickPlate {
  id: number;
  userId: number | null;
  title: string;
  subtitle: string | null;
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
  createdAt: string;
}

export interface PeriodStats {
  startDate: string;
  endDate: string;
  totalDays: number;
  loggedDays: number;
  avgKcal: number;
  avgProtein: number;
  greenDaysCount: number;
  greenDaysPct: number;
  avgCleanEatingPct: number;
}

export interface DailyPoint {
  date: string;
  dayLabel: string;
  kcal: number;
  protein: number;
  inGreenMargin: boolean;
  cleanEatingPct: number;
}

export interface WeekDeltas {
  kcalDelta: number;
  proteinDelta: number;
  greenPctDelta: number;
  cleanPctDelta: number;
}

export interface FourteenDays {
  startDate: string;
  endDate: string;
  summary: PeriodStats;
  points: DailyPoint[];
  previousWeek: PeriodStats;
  currentWeek: PeriodStats;
  deltas: WeekDeltas;
}

export interface CheckIn {
  id: number;
  checkinDate: string;
  weightKg: number;
  waistCm: number | null;
  greenDaysPct: number | null;
  cleanEatingPct: number | null;
  note: string | null;
  createdAt: string;
}

export interface WeekBlock {
  stats: PeriodStats;
  points: DailyPoint[];
  checkIn: CheckIn | null;
}

export interface WeekComparison {
  base: WeekBlock;
  current: WeekBlock;
  deltas: WeekDeltas;
}

export interface CheckInResult {
  checkIn: CheckIn;
  adjustmentSuggested: boolean;
  suggestedDeficitPct: number | null;
  message: string | null;
}

export interface CreateCheckIn {
  checkinDate?: string;
  weightKg: number;
  waistCm?: number | null;
  note?: string | null;
}

export type Sex = 'MALE' | 'FEMALE';

export interface Profile {
  id: number;
  userId: number;
  sex: Sex;
  age: number;
  heightCm: number;
  currentWeightKg: number;
  gymDaysPerWeek: number;
  activityFactor: number;
  deficitPct: number;
  proteinPerKg: number;
  fatPerKg: number;
  updatedAt: string;
  targets: Targets;
  birthDate: string | null;
  requiresBirthDateUpdate: boolean;
}

export interface UpdateProfileRequest {
  age?: number;
  heightCm?: number;
  currentWeightKg?: number;
  gymDaysPerWeek?: number;
  deficitPct?: number;
  birthDate?: string | null;
}

/** @deprecated Use {@link UpdateProfileRequest} instead. */
export type UpdateProfile = UpdateProfileRequest;

export type DailyActivityLevel = 'SEDENTARY' | 'LIGHT' | 'MODERATE' | 'ACTIVE' | 'VERY_ACTIVE' | 'LEGACY';
export type TrainingIntensity = 'LOW' | 'MODERATE' | 'HIGH' | 'LEGACY';
export type TrainingType = 'STRENGTH' | 'CARDIO' | 'MIXED' | 'NONE' | 'LEGACY';

export interface ActivityProfile {
  id: number;
  userId: number;
  dailyActivityLevel: DailyActivityLevel;
  trainingDaysPerWeek: number;
  trainingMinutes: number;
  trainingIntensity: TrainingIntensity;
  trainingType: TrainingType;
  validFrom: string | null;
  validTo: string | null;
  current: boolean;
  createdAt: string;
}

export interface UpdateActivityProfileRequest {
  dailyActivityLevel: DailyActivityLevel;
  trainingDaysPerWeek: number;
  trainingMinutes: number;
  trainingIntensity: TrainingIntensity;
  trainingType: TrainingType;
}

export type PlanStatus = 'DRAFT' | 'ACTIVE' | 'SUPERSEDED' | 'CANCELLED';
export type NutritionModality = 'RECOMPOSITION' | 'FAT_LOSS' | 'BULKING' | 'MAINTENANCE';
export type MetabolicEquation = 'MIFFLIN_ST_JEOR' | 'HARRIS_BENEDICT';

export interface CreatePlanProposalRequest {
  modality?: NutritionModality;
  equation?: MetabolicEquation;
  sex?: Sex;
  age?: number;
  birthDate?: string;
  weightReferenceKg?: number;
  heightCm?: number;
  dailyActivityLevel?: DailyActivityLevel;
  trainingDaysPerWeek?: number;
  trainingMinutes?: number;
  trainingIntensity?: TrainingIntensity;
  trainingType?: TrainingType;
  changeReason?: string;
}

export interface NutritionPlan {
  id: number;
  userId: number;
  version: number | null;
  status: PlanStatus;
  modality: NutritionModality;
  equation: MetabolicEquation;
  sexUsed: Sex;
  ageAtCalculation: number;
  weightReferenceKg: number;
  heightCm: number;
  gerKcal: number;
  activityFactor: number;
  getKcal: number;
  energyAdjustmentPct: number;
  targetKcal: number;
  proteinG: number;
  fatG: number;
  carbsG: number;
  activitySnapshot: Record<string, unknown>;
  calculationParameters: Record<string, unknown>;
  warnings: string[];
  changeReason: string | null;
  validFrom: string | null;
  validTo: string | null;
  createdAt: string;
}

export type NutritionPlanProposal = NutritionPlan;

export interface ConfirmPlanRequest {
  changeReason?: string;
}

/** Select options mirrored from the backend enums (LEGACY included for completeness). */
export const SEXES: readonly Sex[] = ['MALE', 'FEMALE'];
export const DAILY_ACTIVITY_LEVELS: readonly DailyActivityLevel[] = [
  'SEDENTARY', 'LIGHT', 'MODERATE', 'ACTIVE', 'VERY_ACTIVE', 'LEGACY',
];
export const TRAINING_INTENSITIES: readonly TrainingIntensity[] = ['LOW', 'MODERATE', 'HIGH', 'LEGACY'];
export const TRAINING_TYPES: readonly TrainingType[] = ['STRENGTH', 'CARDIO', 'MIXED', 'NONE', 'LEGACY'];
export const NUTRITION_MODALITIES: readonly NutritionModality[] = [
  'RECOMPOSITION', 'FAT_LOSS', 'BULKING', 'MAINTENANCE',
];
export const METABOLIC_EQUATIONS: readonly MetabolicEquation[] = ['MIFFLIN_ST_JEOR', 'HARRIS_BENEDICT'];
