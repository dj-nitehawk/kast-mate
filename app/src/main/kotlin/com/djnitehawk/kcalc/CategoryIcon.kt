package com.djnitehawk.kcalc

/**
 * Icons for categories, in picker order. Entry names are saved as [Category.icon] overrides, so don't rename
 * entries. [words] pick an icon from a category's name; keep them unambiguous, since a letter badge beats a wrong icon.
 * Two-word names are written joined ("ubereats"), and win over their words' own icons.
 */
enum class CategoryIcon(val drawable: Int, words: String) {
    // Food and drink
    Food(R.drawable.ic_restaurant, "food meal eat eating restaurant dining dinner lunch breakfast brunch snack ubereats grabfood foodpanda"),
    FastFood(R.drawable.ic_fastfood, "fastfood burger mcdonalds kfc"),
    Pizza(R.drawable.ic_local_pizza, "pizza"),
    Noodles(R.drawable.ic_ramen_dining, "noodle ramen pho"),
    Takeout(R.drawable.ic_takeout_dining, "takeout takeaway"),
    Bakery(R.drawable.ic_bakery_dining, "bakery bread pastry pastries croissant donut doughnut"),
    Dessert(R.drawable.ic_icecream, "dessert icecream gelato sweet"),
    Coffee(R.drawable.ic_cafe, "coffee cafe café tea coffeeshop"),
    Water(R.drawable.ic_local_drink, "water juice smoothie"),
    Drinks(R.drawable.ic_bar, "drink bar beer alcohol pub cocktail booze"),
    Wine(R.drawable.ic_wine_bar, "wine winery vineyard"),
    Groceries(R.drawable.ic_grocery, "grocery groceries supermarket minimart convenience"),

    // Stay
    Hotel(R.drawable.ic_hotel, "hotel hostel accommodation accomodation lodging stay airbnb bnb guesthouse resort room"),
    Apartment(R.drawable.ic_apartment, "apartment condo"),
    House(R.drawable.ic_house, "house villa rent"),
    Cabin(R.drawable.ic_cabin, "cabin cottage chalet camping camp campsite glamping"),

    // Getting around
    Flight(R.drawable.ic_flight, "flight airfare airline plane airport"),
    Luggage(R.drawable.ic_luggage, "luggage baggage suitcase"),
    Taxi(R.drawable.ic_taxi, "taxi cab grab uber bolt rideshare tuktuk"),
    Bus(R.drawable.ic_bus, "bus coach shuttle transport transportation transit commute"),
    Train(R.drawable.ic_train, "train rail railway metro subway mrt bts skytrain tram"),
    Boat(R.drawable.ic_directions_boat, "boat ferry cruise"),
    Sailing(R.drawable.ic_sailing, "sailing sail yacht sailboat"),
    Car(R.drawable.ic_car, "car toll"),
    CarRental(R.drawable.ic_car_rental, "rental carrental hire"),
    Fuel(R.drawable.ic_gas_station, "fuel gas petrol gasoline diesel"),
    Charging(R.drawable.ic_ev_station, "charging charger ev"),
    Parking(R.drawable.ic_local_parking, "parking"),
    Scooter(R.drawable.ic_two_wheeler, "scooter motorbike motorcycle moped"),
    Bike(R.drawable.ic_pedal_bike, "bike bicycle cycling"),

    // Sights and activities
    Sightseeing(R.drawable.ic_camera, "sightseeing sight photo photography attraction landmark"),
    Guide(R.drawable.ic_map, "guide tourguide map"),
    Museum(R.drawable.ic_museum, "museum gallery exhibition"),
    Temple(R.drawable.ic_temple_buddhist, "temple wat pagoda shrine"),
    Church(R.drawable.ic_church, "church cathedral"),
    Mosque(R.drawable.ic_mosque, "mosque"),
    Park(R.drawable.ic_park, "park garden"),
    Zoo(R.drawable.ic_pets, "zoo safari pet animal"),
    Tickets(R.drawable.ic_ticket, "ticket activity activities entry admission event show concert excursion"),
    ThemePark(R.drawable.ic_attractions, "themepark amusement funfair disneyland disney"),
    Movies(R.drawable.ic_movie, "movie cinema film"),
    Theater(R.drawable.ic_theater_comedy, "theater theatre musical opera"),
    Music(R.drawable.ic_music_note, "music karaoke"),
    Celebration(R.drawable.ic_celebration, "celebration festival wedding birthday"),
    Nightlife(R.drawable.ic_nightlife, "nightlife club party entertainment"),
    Casino(R.drawable.ic_casino, "casino gambling"),
    Outdoors(R.drawable.ic_hiking, "tour trek trekking hike hiking outdoor nature adventure"),
    Beach(R.drawable.ic_beach, "beach island"),
    Pool(R.drawable.ic_pool, "pool swim swimming waterpark"),
    Diving(R.drawable.ic_scuba_diving, "diving dive scuba snorkel snorkeling"),
    Surfing(R.drawable.ic_surfing, "surf surfing"),
    Kayaking(R.drawable.ic_kayaking, "kayak kayaking canoe canoeing rafting"),
    Skiing(R.drawable.ic_downhill_skiing, "ski skiing snowboard snowboarding"),
    Golf(R.drawable.ic_golf_course, "golf"),
    Sports(R.drawable.ic_sports_soccer, "sport football soccer stadium"),
    Gym(R.drawable.ic_fitness_center, "gym fitness workout yoga"),
    Spa(R.drawable.ic_spa, "spa massage wellness salon beauty"),
    Haircut(R.drawable.ic_content_cut, "haircut hair barber hairdresser"),
    Classes(R.drawable.ic_school, "class course lesson school cookingclass"),

    // Shopping
    Shopping(R.drawable.ic_shopping_bag, "shopping shop mall market"),
    Clothes(R.drawable.ic_checkroom, "clothes clothing apparel shoe"),
    Electronics(R.drawable.ic_devices, "electronics electronic gadget"),
    Books(R.drawable.ic_menu_book, "book bookstore bookshop"),
    Jewelry(R.drawable.ic_diamond, "jewelry jewellery jewel"),
    Toys(R.drawable.ic_toys, "toy"),
    Gifts(R.drawable.ic_gift, "gift souvenir present"),
    Flowers(R.drawable.ic_local_florist, "flower florist"),
    Smoking(R.drawable.ic_smoking_rooms, "cigarette cigar smoking tobacco vape"),

    // Health and family
    Health(R.drawable.ic_pharmacy, "health medicine pharmacy"),
    Medical(R.drawable.ic_medical_services, "medical doctor hospital clinic dentist dental"),
    Vaccines(R.drawable.ic_vaccines, "vaccine vaccination"),
    Insurance(R.drawable.ic_health_and_safety, "insurance"),
    Kids(R.drawable.ic_child_friendly, "kid children baby childcare nanny"),

    // Services
    Phone(R.drawable.ic_sim_card, "sim esim phone mobile data internet wifi"),
    Laundry(R.drawable.ic_laundry, "laundry washing"),
    Restroom(R.drawable.ic_wc, "toilet restroom wc bathroom"),
    Post(R.drawable.ic_local_post_office, "post postage postcard mail shipping"),
    Utilities(R.drawable.ic_bolt, "utility utilities electricity"),
    Work(R.drawable.ic_work, "work business coworking office"),
    Subscriptions(R.drawable.ic_subscriptions, "subscription streaming netflix spotify"),
    Documents(R.drawable.ic_description, "document paperwork passport permit"),

    // Money
    Fees(R.drawable.ic_receipt, "fee visa tax bill"),
    Cash(R.drawable.ic_atm, "cash atm withdrawal"),
    Exchange(R.drawable.ic_currency_exchange, "exchange currency forex moneychanger"),
    Bank(R.drawable.ic_account_balance, "bank banking"),
    Card(R.drawable.ic_credit_card, "card creditcard"),
    Savings(R.drawable.ic_savings, "saving buffer reserve contingency emergency"),
    Tips(R.drawable.ic_money, "tip"),
    Charity(R.drawable.ic_volunteer_activism, "charity donation volunteer"),
    Misc(R.drawable.ic_category, "misc miscellaneous other extra general sundry");

    val words = words.split(' ').toSet()

    companion object {
        /** The icon saved as [name], or null if it's unknown (renamed or removed), where `valueOf` would throw. */
        fun named(name: String?): CategoryIcon? = entries.find { it.name == name }

        /**
         * The icon for the first word of [name] that suggests one, trying it joined with the next word first, so "Uber
         * Eats" is food rather than a taxi.
         */
        fun detect(name: String): CategoryIcon? {
            val words = name.lowercase().split(nonWord).filter { it.isNotEmpty() }
            return words.indices.firstNotNullOfOrNull { i -> words.getOrNull(i + 1)?.let { match(words[i] + it) } ?: match(words[i]) }
        }

        private val nonWord = Regex("""[^\p{L}\p{N}]+""")

        /** Tries singular forms too, so plurals match. */
        private fun match(word: String) =
            entries.firstOrNull { word in it.words || word.removeSuffix("s") in it.words || word.removeSuffix("es") in it.words }

        // First entry of each section above, with its title; keep in step when adding a section.
        private val sectionStarts = listOf(
            Food to "Food and drink",
            Hotel to "Stay",
            Flight to "Getting around",
            Sightseeing to "Sights and activities",
            Shopping to "Shopping",
            Health to "Health and family",
            Phone to "Services",
            Fees to "Money",
        )

        /** The picker's sections: each title with its icons, in entry order. */
        val sections: List<Pair<String, List<CategoryIcon>>>
            get() = sectionStarts.mapIndexed { i, (start, title) ->
                title to entries.subList(start.ordinal, sectionStarts.getOrNull(i + 1)?.first?.ordinal ?: entries.size)
            }
    }
}

/** The entry name spaced into words ("FastFood" is "Fast Food"), for screen readers. */
val CategoryIcon.label: String get() = name.replace(wordBoundary, " ")

private val wordBoundary = Regex("(?<=[a-z])(?=[A-Z])")

/** The user's pick, else the icon the name suggests, else null (shown as a letter badge). */
val Category.shownIcon get() = CategoryIcon.named(icon) ?: CategoryIcon.detect(name)
