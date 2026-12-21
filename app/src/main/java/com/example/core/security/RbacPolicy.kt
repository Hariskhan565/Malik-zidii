package com.example.core.security

import com.example.domain.models.Permission
import com.example.domain.models.UserRole

object RbacPolicy {
    fun canManageProducts(role: UserRole): Boolean = role == UserRole.ADMIN
    fun canViewCostPrices(role: UserRole): Boolean = role == UserRole.ADMIN || role == UserRole.SELLER
    fun canManageSellers(role: UserRole): Boolean = role == UserRole.ADMIN
    fun canManageExpenses(role: UserRole): Boolean = role == UserRole.ADMIN
    fun canManageSettings(role: UserRole): Boolean = role == UserRole.ADMIN
    fun canViewAuditLogs(role: UserRole): Boolean = role == UserRole.ADMIN
    fun canProcessPosSale(role: UserRole, sellerPermissions: Set<String> = emptySet()): Boolean =
        role == UserRole.ADMIN || (role == UserRole.SELLER && sellerPermissions.contains(Permission.PROCESS_SALES.name))
    fun canUpdateStock(role: UserRole, sellerPermissions: Set<String> = emptySet()): Boolean =
        role == UserRole.ADMIN || (role == UserRole.SELLER && sellerPermissions.contains(Permission.UPDATE_STOCK.name))
    fun canRecordPayment(role: UserRole, sellerPermissions: Set<String> = emptySet()): Boolean =
        role == UserRole.ADMIN || (role == UserRole.SELLER && sellerPermissions.contains(Permission.RECORD_PAYMENTS.name))
    fun canAccessCustomerDirectory(role: UserRole): Boolean =
        role == UserRole.ADMIN || role == UserRole.SELLER
    fun isStaff(role: UserRole): Boolean = role == UserRole.ADMIN || role == UserRole.SELLER
}
