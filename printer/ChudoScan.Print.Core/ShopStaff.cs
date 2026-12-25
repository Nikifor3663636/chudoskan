using System.Globalization;
using System.Text.Json.Nodes;

namespace ChudoScan.Print.Core;

/// <summary>Співробітник магазину; Approved = false — реєстрацію ще не підтвердили, друкувати не може.</summary>
public sealed record StaffPerson(string Name, string Job, bool Approved, int Today, DateTimeOffset? LastPrint)
{
    public string JobTitle => Job switch
    {
        "manager" => "Керуючий", "senior" => "Заступник", "seller" => "Продавець", "cashier" => "Касир", _ => "",
    };
}

/// <summary>Відповідь print_shop_staff(): адреса магазину і всі, хто в ньому зареєстрований.</summary>
public sealed record ShopStaff(string Address, IReadOnlyList<StaffPerson> People)
{
    /// <summary>null — ПК не підключено до магазину.</summary>
    public static ShopStaff? Parse(string json)
    {
        if (JsonNode.Parse(json) is not JsonObject o) return null;
        var people = (o["staff"] as JsonArray ?? []).OfType<JsonObject>().Select(p => new StaffPerson(
            p["name"]?.GetValue<string>() is { Length: > 0 } name ? name : "Без імені",
            p["job"]?.GetValue<string>() ?? "", p["approved"]?.GetValue<bool>() ?? false, p["today"]?.GetValue<int>() ?? 0,
            p["last_at"]?.GetValue<string>() is { } at ? DateTimeOffset.Parse(at, CultureInfo.InvariantCulture) : null)).ToList();
        return new ShopStaff(o["address"]?.GetValue<string>() ?? "", people);
    }
}
