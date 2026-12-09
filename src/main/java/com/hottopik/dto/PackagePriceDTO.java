package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá

// DTO cấu hình bảng giá và trạng thái đề xuất điều chỉnh giá các gói VIP.
// ===== PackagePriceDTO: GIÁ GÓI (DỮ LIỆU MẪU CŨ) =====
// Dùng ở OperationService
public class PackagePriceDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Long id; // id (khoá chính)
    private String packageCode; // mã gói
    private String name; // tên
    private int durationDays; // số ngày hiệu lực
    private double currentPrice; // giá hiện tại
    private double proposedPrice; // giá đề xuất
    private String proposalStatus; // ACTIVE, PROPOSED, REJECTED
    private String description; // mô tả

    public PackagePriceDTO() {} // constructor rỗng (JPA / Spring cần)

    public PackagePriceDTO(Long id, String packageCode, String name, int durationDays, // constructor
                           double currentPrice, double proposedPrice, String proposalStatus, // giá hiện tại, giá đề xuất, trạng thái đề xuất
                           String description) { // mô tả
        this.id = id; // gán id
        this.packageCode = packageCode; // gán packageCode
        this.name = name; // gán name
        this.durationDays = durationDays; // gán durationDays
        this.currentPrice = currentPrice; // gán currentPrice
        this.proposedPrice = proposedPrice; // gán proposedPrice
        this.proposalStatus = proposalStatus; // gán proposalStatus
        this.description = description; // gán description
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getPackageCode() { return packageCode; } // getter packageCode
    public void setPackageCode(String packageCode) { this.packageCode = packageCode; } // setter packageCode

    public String getName() { return name; } // getter name
    public void setName(String name) { this.name = name; } // setter name

    public int getDurationDays() { return durationDays; } // getter durationDays
    public void setDurationDays(int durationDays) { this.durationDays = durationDays; } // setter durationDays

    public double getCurrentPrice() { return currentPrice; } // getter currentPrice
    public void setCurrentPrice(double currentPrice) { this.currentPrice = currentPrice; } // setter currentPrice

    public double getProposedPrice() { return proposedPrice; } // getter proposedPrice
    public void setProposedPrice(double proposedPrice) { this.proposedPrice = proposedPrice; } // setter proposedPrice

    public String getProposalStatus() { return proposalStatus; } // getter proposalStatus
    public void setProposalStatus(String proposalStatus) { this.proposalStatus = proposalStatus; } // setter proposalStatus

    public String getDescription() { return description; } // getter description
    public void setDescription(String description) { this.description = description; } // setter description
}
