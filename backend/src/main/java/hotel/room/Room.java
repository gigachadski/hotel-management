package hotel.room;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.BatchSize;
import hotel.user.User;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Номер готелю.
 */
@Entity
@Table(name = "rooms")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String number;

    @Column(nullable = false)
    private String name;

    @ManyToOne(optional = false)
    @JoinColumn(name = "category_id")
    private RoomCategory category;

    @Column(nullable = false)
    private int floor;

    /** Максимальна кількість гостей. */
    @Column(nullable = false)
    private int capacity;

    /** Кількість спальних місць. */
    @Column(nullable = false)
    private int beds;

    @Column(name = "area_sqm", precision = 6, scale = 1)
    private BigDecimal areaSqm;

    @Column(name = "price_per_night", nullable = false, precision = 10, scale = 2)
    private BigDecimal pricePerNight;

    private String description;

    /** Зручності, по одній на рядок. */
    private String amenities;

    @Enumerated(EnumType.STRING)
    @Column(name = "housekeeping_status", nullable = false)
    private HousekeepingStatus housekeepingStatus = HousekeepingStatus.CLEAN;

    @Enumerated(EnumType.STRING)
    @Column(name = "cleaning_type")
    private CleaningType cleaningType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "housekeeping_assignee_id")
    private User housekeepingAssignee;

    @Column(name = "housekeeping_updated_at")
    private Instant housekeepingUpdatedAt;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    private long version;

    @OneToMany(mappedBy = "room", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    @BatchSize(size = 50)
    private List<RoomPhoto> photos = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public List<String> getAmenityList() {
        if (amenities == null || amenities.isBlank()) {
            return List.of();
        }
        return Arrays.stream(amenities.split("\n")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public void setAmenityList(List<String> list) {
        this.amenities = list == null ? null : String.join("\n",
                list.stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList());
    }

    public Long getId() {
        return id;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public RoomCategory getCategory() {
        return category;
    }

    public void setCategory(RoomCategory category) {
        this.category = category;
    }

    public int getFloor() {
        return floor;
    }

    public void setFloor(int floor) {
        this.floor = floor;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public int getBeds() {
        return beds;
    }

    public void setBeds(int beds) {
        this.beds = beds;
    }

    public BigDecimal getAreaSqm() {
        return areaSqm;
    }

    public void setAreaSqm(BigDecimal areaSqm) {
        this.areaSqm = areaSqm;
    }

    public BigDecimal getPricePerNight() {
        return pricePerNight;
    }

    public void setPricePerNight(BigDecimal pricePerNight) {
        this.pricePerNight = pricePerNight;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public HousekeepingStatus getHousekeepingStatus() {
        return housekeepingStatus;
    }

    public void setHousekeepingStatus(HousekeepingStatus housekeepingStatus) {
        this.housekeepingStatus = housekeepingStatus;
    }

    public CleaningType getCleaningType() {
        return cleaningType;
    }

    public void setCleaningType(CleaningType cleaningType) {
        this.cleaningType = cleaningType;
    }

    public User getHousekeepingAssignee() {
        return housekeepingAssignee;
    }

    public void setHousekeepingAssignee(User housekeepingAssignee) {
        this.housekeepingAssignee = housekeepingAssignee;
    }

    public Instant getHousekeepingUpdatedAt() {
        return housekeepingUpdatedAt;
    }

    public void setHousekeepingUpdatedAt(Instant housekeepingUpdatedAt) {
        this.housekeepingUpdatedAt = housekeepingUpdatedAt;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public List<RoomPhoto> getPhotos() {
        return photos;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
