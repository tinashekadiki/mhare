package zw.ac.uz.emhare.admissions.application;

import java.util.UUID;

/** Capacity already reserved by open review or a successful downstream choice. @author Tinashe K */
public record ProgrammeCapacityOccupancy(UUID programmeId, long occupiedPlaces) {}
