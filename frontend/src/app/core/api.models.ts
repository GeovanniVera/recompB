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

export interface MacroTotals {
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
}

/** @deprecated Use {@link MacroTotals} instead. */
export type Macros = MacroTotals;

/** Meal buckets mirrored from the backend MealType enum. */
export type MealType =
  | 'BREAKFAST'
  | 'LUNCH'
  | 'DINNER'
  | 'SNACK'
  | 'PRE_WORKOUT'
  | 'POST_WORKOUT'
  | 'UNCLASSIFIED';

export const MEAL_TYPES: readonly MealType[] = [
  'BREAKFAST', 'LUNCH', 'DINNER', 'SNACK', 'PRE_WORKOUT', 'POST_WORKOUT', 'UNCLASSIFIED',
];

export const MEAL_TYPE_LABELS: Record<MealType, string> = {
  BREAKFAST: 'Desayuno',
  LUNCH: 'Almuerzo',
  DINNER: 'Cena',
  SNACK: 'Snack',
  PRE_WORKOUT: 'Pre entrenamiento',
  POST_WORKOUT: 'Post entrenamiento',
  UNCLASSIFIED: 'Sin clasificar',
};

/** Origin of a meal entry, mirrored from EntrySourceType. */
export type EntrySourceType = 'FOOD' | 'RECIPE' | 'OFF_PLAN' | 'QUICK_PLATE' | 'LEGACY';

export const ENTRY_SOURCE_TYPES: readonly EntrySourceType[] = [
  'FOOD', 'RECIPE', 'OFF_PLAN', 'QUICK_PLATE', 'LEGACY',
];

export const ENTRY_SOURCE_TYPE_LABELS: Record<EntrySourceType, string> = {
  FOOD: 'Alimento',
  RECIPE: 'Receta',
  OFF_PLAN: 'Fuera de plan',
  QUICK_PLATE: 'Plato rápido',
  LEGACY: 'Legacy',
};

export type FoodBasis = 'PER_100_G' | 'PER_100_ML';
export const FOOD_BASES: readonly FoodBasis[] = ['PER_100_G', 'PER_100_ML'];
export const FOOD_BASIS_LABELS: Record<FoodBasis, string> = {
  PER_100_G: 'Por 100 g',
  PER_100_ML: 'Por 100 ml',
};

export type FoodScope = 'SYSTEM' | 'CUSTOM';
export const FOOD_SCOPES: readonly FoodScope[] = ['SYSTEM', 'CUSTOM'];
export const FOOD_SCOPE_LABELS: Record<FoodScope, string> = {
  SYSTEM: 'Sistema',
  CUSTOM: 'Personalizado',
};

export type RecipeStatus = 'ACTIVE' | 'ARCHIVED';
export const RECIPE_STATUSES: readonly RecipeStatus[] = ['ACTIVE', 'ARCHIVED'];
export const RECIPE_STATUS_LABELS: Record<RecipeStatus, string> = {
  ACTIVE: 'Activa',
  ARCHIVED: 'Archivada',
};

/** A logged meal entry, mirrored field-for-field from the backend response. */
export interface MealEntry {
  id: number;
  entryName: string;
  foodItemId: number | null;
  recipeId: number | null;
  grams: number | null;
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
  isOffPlan: boolean;
  /** Legacy field still returned by the backend; prefer `loggedAt`. */
  loggedTime: string | null;
  mealType: MealType;
  sourceType: EntrySourceType;
  quantity: number | null;
  unitId: number | null;
  unitLabel: string | null;
  gramsEquivalent: number | null;
  loggedAt: string | null;
  updatedAt: string | null;
}

export interface DailySummary {
  date: string;
  isGymDay: boolean;
  waterMl: number;
  waterTargetMl: number;
  /** Null when the date has no recorded plan (historical dates). */
  targets: Targets | null;
  consumed: MacroTotals;
  remaining: MacroTotals | null;
  missingToTmb: number;
  inGreenMargin: boolean;
  cleanEatingPct: number;
  entries: MealEntry[];
  planVersion: number | null;
  hasPlan: boolean;
}

/** A unit of measure available for a food item (e.g. "taza", "pieza"). */
export interface FoodUnit {
  id: number;
  foodItemId: number;
  label: string;
  gramsEquivalent: number | null;
  isDefault: boolean;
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
  scope: FoodScope;
  basis: FoodBasis;
  brand?: string | null;
  units: FoodUnit[];
}

export interface CreateMealEntryRequest {
  sourceType: EntrySourceType;
  foodItemId?: number;
  unitId?: number;
  quantity?: number;
  recipeId?: number;
  portionCount?: number;
  consumedGrams?: number;
  entryName?: string;
  kcal?: number;
  protein?: number;
  carbs?: number;
  fat?: number;
  mealType?: MealType;
  loggedAt?: string;
}

export interface UpdateMealEntryRequest {
  mealType?: MealType;
  loggedAt?: string;
  quantity?: number;
}

/** Macro figures as returned inside recipe responses (note the `G` suffix). */
export interface MacroBreakdown {
  kcal: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
}

/** Mirrors the backend RecipeResponse returned by GET /api/recipes. */
export interface RecipeSummary {
  id: number;
  title: string;
  description: string | null;
  portions: number | null;
  totalWeightG: number;
  finalWeightG: number;
  status: RecipeStatus;
  createdAt: string;
  updatedAt: string;
  totals: MacroBreakdown;
  perPortion: MacroBreakdown;
  per100gFinal: MacroBreakdown;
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
