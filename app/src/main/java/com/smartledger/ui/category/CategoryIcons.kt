package com.smartledger.ui.category

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Work
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 分类图标。预算页按用户选择的 key 显示；未选择时按分类名称回退。
 */
object CategoryIcons {

    data class Item(val key: String, val icon: ImageVector)

    val all: List<Item> = listOf(
        Item("Restaurant", Icons.Outlined.Restaurant),
        Item("DirectionsBus", Icons.Outlined.DirectionsBus),
        Item("DirectionsCar", Icons.Outlined.DirectionsCar),
        Item("ShoppingBag", Icons.Outlined.ShoppingBag),
        Item("ShoppingCart", Icons.Outlined.ShoppingCart),
        Item("SportsEsports", Icons.Outlined.SportsEsports),
        Item("OndemandVideo", Icons.Outlined.OndemandVideo),
        Item("Home", Icons.Outlined.Home),
        Item("Phone", Icons.Outlined.Phone),
        Item("LocalHospital", Icons.Outlined.LocalHospital),
        Item("FavoriteBorder", Icons.Outlined.FavoriteBorder),
        Item("School", Icons.Outlined.School),
        Item("MenuBook", Icons.Outlined.MenuBook),
        Item("AttachMoney", Icons.Outlined.AttachMoney),
        Item("Work", Icons.Outlined.Work),
        Item("TrendingUp", Icons.Outlined.TrendingUp),
        Item("CardGiftcard", Icons.Outlined.CardGiftcard),
        Item("SwapHoriz", Icons.Outlined.SwapHoriz),
        Item("CreditCard", Icons.Outlined.CreditCard),
        Item("MoreHoriz", Icons.Outlined.MoreHoriz)
    )

    private val byKey = all.associate { it.key to it.icon }

    fun resolve(iconKey: String, name: String): ImageVector {
        byKey[iconKey]?.let { return it }
        val byName = when (name) {
            "餐饮" -> "Restaurant"
            "交通" -> "DirectionsBus"
            "购物" -> "ShoppingBag"
            "娱乐" -> "OndemandVideo"
            "居住" -> "Home"
            "医疗" -> "FavoriteBorder"
            "教育" -> "MenuBook"
            "通讯" -> "Phone"
            "日用" -> "ShoppingCart"
            "信贷还款" -> "CreditCard"
            "工资" -> "AttachMoney"
            "理财" -> "TrendingUp"
            "红包" -> "CardGiftcard"
            "转账" -> "SwapHoriz"
            else -> "MoreHoriz"
        }
        return byKey[byName] ?: Icons.Outlined.MoreHoriz
    }
}
