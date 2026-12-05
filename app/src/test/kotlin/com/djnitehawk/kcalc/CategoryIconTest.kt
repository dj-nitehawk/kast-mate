package com.djnitehawk.kcalc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryIconTest {
    /** Entry names are persisted as a category's icon override, so they must not change. */
    @Test
    fun entryNamesAreStable() {
        assertEquals(
            listOf(
                "Food", "FastFood", "Pizza", "Noodles", "Takeout", "Bakery", "Dessert", "Coffee", "Water", "Drinks", "Wine",
                "Groceries", "Hotel", "Apartment", "House", "Cabin", "Flight", "Luggage", "Taxi", "Bus", "Train", "Boat",
                "Sailing", "Car", "CarRental", "Fuel", "Charging", "Parking", "Scooter", "Bike", "Sightseeing", "Guide",
                "Museum", "Temple", "Church", "Mosque", "Park", "Zoo", "Tickets", "ThemePark", "Movies", "Theater", "Music",
                "Celebration", "Nightlife", "Casino", "Outdoors", "Beach", "Pool", "Diving", "Surfing", "Kayaking", "Skiing",
                "Golf", "Sports", "Gym", "Spa", "Haircut", "Classes", "Shopping", "Clothes", "Electronics", "Books", "Jewelry",
                "Toys", "Gifts", "Flowers", "Smoking", "Health", "Medical", "Vaccines", "Insurance", "Kids", "Phone", "Laundry",
                "Restroom", "Post", "Utilities", "Work", "Subscriptions", "Documents", "Fees", "Cash", "Exchange", "Bank",
                "Card", "Savings", "Tips", "Charity", "Misc",
            ),
            CategoryIcon.entries.map { it.name },
        )
    }

    @Test
    fun pickerSectionsHoldEveryIconOnceInOrder() {
        assertEquals(CategoryIcon.entries, CategoryIcon.sections.flatMap { it.second })
        CategoryIcon.sections.forEach { (title, icons) -> assertTrue(title, icons.isNotEmpty()) }
    }

    @Test
    fun everyKeywordDetectsItsOwnIcon() {
        CategoryIcon.entries.forEach { icon ->
            icon.words.forEach { word -> assertEquals("\"$word\"", icon, CategoryIcon.detect(word)) }
        }
    }

    @Test
    fun detectsFromTheFirstWordThatSuggestsAnIcon() {
        assertEquals(CategoryIcon.Food, CategoryIcon.detect("Food"))
        assertEquals(CategoryIcon.Food, CategoryIcon.detect("My trip food"))
        assertEquals(CategoryIcon.Coffee, CategoryIcon.detect("Coffee & Snacks"))
        assertEquals(CategoryIcon.Coffee, CategoryIcon.detect("Café"))
    }

    @Test
    fun joinedWordsWinOverTheirParts() {
        assertEquals(CategoryIcon.Food, CategoryIcon.detect("Uber Eats"))
        assertEquals(CategoryIcon.Taxi, CategoryIcon.detect("Uber"))
        assertEquals(CategoryIcon.CarRental, CategoryIcon.detect("Car rental"))
        assertEquals(CategoryIcon.Dessert, CategoryIcon.detect("Ice-cream"))
    }

    @Test
    fun pluralsMatchTheirSingular() {
        assertEquals(CategoryIcon.Hotel, CategoryIcon.detect("Hotels"))
        assertEquals(CategoryIcon.Fees, CategoryIcon.detect("Taxes"))
        assertEquals(CategoryIcon.Books, CategoryIcon.detect("2nd hand books"))
    }

    @Test
    fun unknownOrBlankNamesHaveNoIcon() {
        assertNull(CategoryIcon.detect("Xyzzy"))
        assertNull(CategoryIcon.detect("   "))
        assertNull(CategoryIcon.detect(""))
    }

    @Test
    fun shownIconPrefersTheUsersPick() {
        assertEquals(CategoryIcon.Pizza, Category("1", "Food", 0, icon = "Pizza").shownIcon)
        assertEquals(CategoryIcon.Food, Category("1", "Food", 0, icon = "NoSuchIcon").shownIcon)
        assertEquals(CategoryIcon.Food, Category("1", "Food", 0).shownIcon)
        assertNull(Category("1", "Xyzzy", 0).shownIcon)
    }
}
