export type StudentConversionSummary = {
  id: string;
  status: "PROVISIONING" | "COMPLETED" | "FAILED";
  financeProvisioningStatus: "PENDING" | "COMPLETED" | "FAILED";
  portalProvisioningStatus: "PENDING" | "COMPLETED" | "FAILED";
  sourceApplicationId: string;
  sourceOfferId: string;
  studentId: string;
  studentNumber: string;
  studentStatus: StudentStatus;
  programmeEnrolmentId: string;
  programmeId: string;
  programmeVersionId: string | null;
  programmeCode: string;
  programmeName: string;
  programmeEnrolmentStatus:
    | "PROVISIONING"
    | "ACTIVE"
    | "DEFERRED"
    | "SUSPENDED"
    | "TRANSFERRED"
    | "WITHDRAWN"
    | "COMPLETED";
  requestedAt: string;
  completedAt: string | null;
  failureReason: string | null;
  retryCount: number;
  lastRetryAt: string | null;
  lastRetryByUserId: string | null;
  lastRetryReason: string | null;
};

export type StudentStatus =
  | "PROVISIONING"
  | "ACTIVE"
  | "SUSPENDED"
  | "WITHDRAWN"
  | "DEFERRED"
  | "GRADUATED"
  | "DECEASED"
  | "EXPELLED"
  | "INACTIVE";

export type StudentType =
  | "REGULAR"
  | "PART_TIME"
  | "BLOCK_RELEASE"
  | "DISTANCE"
  | "OCCASIONAL"
  | "WINTER_SCHOOL"
  | "EXCHANGE";

export type RegistrationStatus =
  "DRAFT" | "SUBMITTED" | "ACADEMIC_APPROVED" | "CONFIRMED" | "REJECTED" | "CANCELLED";
export type RegistrationType = "NORMAL" | "LATE" | "AMENDMENT";

export type StudentProgrammeEnrolmentSummary = {
  id: string;
  programmeId: string;
  programmeVersionId: string | null;
  programmeCode: string;
  programmeName: string;
  intakeId: string;
  commencementDate: string;
  status:
    | "PROVISIONING"
    | "ACTIVE"
    | "DEFERRED"
    | "SUSPENDED"
    | "TRANSFERRED"
    | "WITHDRAWN"
    | "COMPLETED";
  statusReason: string;
  approvedAt: string | null;
};

export type StudentWorkspaceSummary = {
  id: string;
  studentNumber: string;
  firstName: string;
  middleNames: string | null;
  lastName: string;
  primaryEmail: string;
  primaryPhone: string | null;
  dateOfBirth: string | null;
  genderCode: string | null;
  disabilityStatusCode: string | null;
  studentType?: StudentType;
  status: StudentStatus;
  statusEffectiveFrom?: string | null;
  statusEffectiveUntil?: string | null;
  photoDocumentId?: string | null;
  postalAddress?: string | null;
  residentialAddress?: string | null;
  emergencyContactName?: string | null;
  emergencyContactRelationship?: string | null;
  emergencyContactPhone?: string | null;
  emergencyContactEmail?: string | null;
  nextOfKinName?: string | null;
  nextOfKinRelationship?: string | null;
  nextOfKinPhone?: string | null;
  nextOfKinEmail?: string | null;
  nextOfKinAddress?: string | null;
  medicalInformation?: string | null;
  expectedGraduationYear?: number | null;
  currentSpecialisation?: string | null;
  activatedAt: string | null;
  version?: number;
  programmeEnrolments: StudentProgrammeEnrolmentSummary[];
  programmeEnrolmentCount?: number;
  activeProgrammeEnrolmentCount?: number;
  defaultProgrammeEnrolment?: StudentProgrammeEnrolmentSummary | null;
};

export type StudentProfileSummary = Omit<
  StudentWorkspaceSummary,
  "activatedAt" | "programmeEnrolments"
> & {
  studentType: StudentType;
  version: number;
};

export type StudentLifecycleRequestSummary = {
  id: string;
  studentId: string;
  studentNumber: string;
  studentName: string;
  requestType: "STATUS_CHANGE" | "STUDENT_TYPE_CHANGE";
  requestedStatus: StudentStatus | null;
  requestedStudentType: StudentType | null;
  effectiveFrom: string | null;
  effectiveUntil: string | null;
  reason: string;
  requestStatus: "PENDING" | "APPROVED" | "REJECTED" | "APPLIED";
  requestedByUserId: string;
  requestedAt: string;
  decidedByUserId: string | null;
  decidedAt: string | null;
  decisionReason: string | null;
  appliedAt: string | null;
  version: number;
};

export type StudentIdentityCardStatus =
  | "REQUESTED"
  | "GENERATING"
  | "ISSUED"
  | "REPLACED"
  | "LOST"
  | "STOLEN"
  | "EXPIRED"
  | "CANCELLED"
  | "FAILED";

export type StudentIdentityCardSummary = {
  id: string;
  studentId: string;
  studentNumber: string;
  cardholderName: string;
  cardNumber: string;
  cardVersion: number;
  status: StudentIdentityCardStatus;
  programmeCode: string;
  programmeName: string;
  academicUnitCode: string;
  academicUnitName: string;
  photoDocumentId: string;
  barcodePayload: string;
  issueDate: string;
  expiryDate: string;
  generatedDocumentId: string | null;
  requestedAt: string;
  issuedAt: string | null;
  statusReason: string;
  version: number;
};

export type PageSummary<T> = {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
};

export type RegisteredModuleSummary = {
  id: string;
  curriculumModuleId: string;
  moduleId: string;
  moduleCode: string;
  moduleName: string;
  curriculumModuleType: "COMPULSORY" | "ELECTIVE" | "OPTIONAL";
  creditValue: number;
  minimumMarkRequired: number | null;
  selectionSource: "AUTO_COMPULSORY" | "STUDENT_ELECTIVE" | "STAFF_ELECTIVE" | "CARRY" | "REPEAT";
};

export type RegistrationSummary = {
  id: string;
  registrationNumber: string;
  studentId: string;
  studentNumber: string;
  studentName: string;
  programmeEnrolmentId: string;
  programmeId: string;
  programmeVersionId: string;
  programmeCode: string;
  programmeName: string;
  academicPeriodId: string;
  academicPeriodCode: string;
  academicPeriodName: string;
  academicPeriodStartsOn: string;
  academicPeriodEndsOn: string;
  programmePeriodNumber: number;
  registrationType: RegistrationType;
  status: RegistrationStatus;
  statusReason: string;
  initiatedAt: string;
  submittedAt: string | null;
  academicApprovedAt: string | null;
  confirmedAt: string | null;
  automaticallyConfirmed: boolean;
  registrationWindowId: string | null;
  registrationWindowCode: string | null;
  registrationWindowType: "NORMAL" | "LATE" | null;
  registrationWindowOpensAt: string | null;
  registrationWindowClosesAt: string | null;
  windowOverrideId: string | null;
  completionPolicyCheckedAt: string | null;
  lateRegistration: boolean;
  eligibilityEvidenceJson: string;
  eligibilityCheckedAt: string | null;
  financialClearanceRequestSequence: number;
  financialClearanceRequestedAt: string | null;
  version: number;
  totalCredits: number;
  modules: RegisteredModuleSummary[];
};

export type RegistrationAccessSummary = {
  allowed: boolean;
  registrationType: "NORMAL" | "LATE";
  registrationWindowId: string | null;
  registrationWindowCode: string | null;
  closesAt: string | null;
  overrideId: string | null;
  explanation: string;
};

export type RegistrationWindowType = "NORMAL" | "LATE" | "ADD_DROP" | "AMENDMENT";
export type RegistrationWindowStatus = "DRAFT" | "ACTIVE" | "RETIRED";
export type RegistrationOverrideStatus =
  "REQUESTED" | "APPROVED" | "REJECTED" | "EXPIRED" | "CONSUMED" | "REVOKED";

export type RegistrationWindowSummary = {
  id: string;
  code: string;
  name: string;
  academicPeriodId: string;
  windowType: RegistrationWindowType;
  opensAt: string;
  closesAt: string;
  status: RegistrationWindowStatus;
  programmeLevelId: string | null;
  academicUnitId: string | null;
  programmeId: string | null;
  studentType: StudentType | null;
  studyStage: number | null;
  minimumModuleCount: number | null;
  maximumModuleCount: number | null;
  minimumCredits: number | null;
  maximumCredits: number | null;
  ruleConfigurationJson: string;
  requestedByUserId: string;
  requestedAt: string;
  approvedByUserId: string | null;
  approvedAt: string | null;
  approvalReason: string | null;
  retiredByUserId: string | null;
  retiredAt: string | null;
  retirementReason: string | null;
  version: number;
};

export type RegistrationOverrideSummary = {
  id: string;
  studentId: string;
  studentNumber: string;
  studentName: string;
  programmeEnrolmentId: string;
  programmeCode: string;
  academicPeriodId: string;
  ruleCode: string;
  moduleId: string | null;
  scopeType: "REGISTRATION" | "MODULE" | "RULE";
  scopeId: string | null;
  validFrom: string;
  validUntil: string;
  maximumUses: number;
  consumedUses: number;
  status: RegistrationOverrideStatus;
  requestReason: string;
  evidenceJson: string;
  requestedByUserId: string;
  requestedAt: string;
  decidedByUserId: string | null;
  decidedAt: string | null;
  decisionReason: string | null;
  lastConsumedAt: string | null;
  lastConsumedByUserId: string | null;
  version: number;
};

export type RegistrationAmendmentSummary = {
  id: string;
  registrationSessionId: string;
  registrationNumber: string;
  amendmentNumber: number;
  status: "REQUESTED" | "APPROVED" | "REJECTED" | "APPLIED" | "FAILED";
  reason: string;
  beforeModulesJson: string;
  proposedModulesJson: string;
  eligibilityEvidenceJson: string;
  eligibilityCheckedAt: string | null;
  registrationWindowId: string | null;
  registrationOverrideId: string | null;
  approvalRequired: boolean;
  requestedByUserId: string;
  requestedAt: string;
  decidedByUserId: string | null;
  decidedAt: string | null;
  decisionReason: string | null;
  appliedByUserId: string | null;
  appliedAt: string | null;
  version: number;
};

export type ProgrammeTransferSummary = {
  id: string;
  studentId: string;
  studentNumber: string;
  sourceEnrolmentId: string;
  sourceProgrammeCode: string;
  sourceProgrammeName: string;
  targetProgrammeId: string;
  targetProgrammeVersionId: string;
  targetProgrammeCode: string;
  targetProgrammeName: string;
  sourceAcademicUnitId: string;
  sourceAcademicUnitName: string;
  targetAcademicUnitId: string;
  targetAcademicUnitName: string;
  sourceFacultyId: string;
  sourceFacultyName: string;
  targetFacultyId: string;
  targetFacultyName: string;
  sameFaculty: boolean;
  transferKind: "PROGRAMME_CHANGE" | "INTERNAL_TRANSFER" | "SPECIALISATION_CHANGE";
  requestedSpecialisation: string | null;
  effectiveDate: string;
  equivalenceEvidenceJson: string;
  status: "REQUESTED" | "IN_REVIEW" | "REJECTED" | "APPLIED";
  currentDecisionStage: ProgrammeTransferDecisionStage | null;
  reason: string;
  requestedByUserId: string;
  requestedAt: string;
  decidedByUserId: string | null;
  decidedAt: string | null;
  decisionReason: string | null;
  createdEnrolmentId: string | null;
  appliedAt: string | null;
  decisions: ProgrammeTransferDecisionSummary[];
  version: number;
};

export type ProgrammeTransferDecisionStage =
  | "CURRENT_DEPARTMENT_REVIEW"
  | "TARGET_DEPARTMENT_REVIEW"
  | "CURRENT_FACULTY_APPROVAL"
  | "TARGET_FACULTY_APPROVAL"
  | "REGISTRY_CREDIT_EVALUATION"
  | "REGISTRY_FINAL_APPROVAL";

export type ProgrammeTransferDecisionSummary = {
  id: string;
  decisionStage: ProgrammeTransferDecisionStage;
  stageOrder: number;
  status: "PENDING" | "APPROVED" | "REJECTED" | "SKIPPED";
  requiredCapability: string;
  decisionByUserId: string | null;
  decisionAt: string | null;
  decisionReason: string | null;
  evidenceJson: string;
  version: number;
};

export type RegistrationReportType =
  | "ENROLMENT"
  | "CLASS_LIST"
  | "REGISTRATION_PROGRESS"
  | "LIFECYCLE_CHANGES"
  | "LATE_REGISTRATIONS"
  | "AMENDMENTS"
  | "CAPACITY_EXCEPTIONS"
  | "OVERRIDE_USAGE";

export type RegistrationReportOutputFormat = "PDF" | "CSV" | "XLSX";

export type RegistrationOperationalReportPage = {
  columns: string[];
  rows: Record<string, string>[];
  totalElements: number;
  page: number;
  size: number;
};

export type RegistrationReportRequestSummary = {
  id: string;
  reportType: RegistrationReportType;
  outputFormat: RegistrationReportOutputFormat;
  scopeJson: string;
  status: "REQUESTED" | "GENERATING" | "COMPLETED" | "FAILED";
  requestedByUserId: string;
  requestedAt: string;
  generatedDocumentId: string | null;
  completedAt: string | null;
  failureReason: string | null;
  version: number;
};

// Student Records returns only the fields needed by the campus-service forms.
export type ServiceRegistrationOption = Pick<
  RegistrationSummary,
  | "id"
  | "studentId"
  | "studentNumber"
  | "studentName"
  | "programmeId"
  | "programmeCode"
  | "programmeName"
  | "academicPeriodId"
  | "academicPeriodCode"
  | "academicPeriodStartsOn"
  | "academicPeriodEndsOn"
  | "programmePeriodNumber"
>;
