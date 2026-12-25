using ChudoScan.Print.Core;
using Xunit;

namespace ChudoScan.Print.Tests;

public class ShopStaffTests
{
    [Fact]
    public void ParsesStaff()
    {
        var s = ShopStaff.Parse("""{"address":"вул. Тестова, 1","staff":[{"name":"Оля","job":"manager","approved":true,"today":3,"last_at":"2026-12-25T07:10:00.5+00:00"},{"name":"","job":"","approved":false,"today":0,"last_at":null}]}""")!;
        Assert.Equal("вул. Тестова, 1", s.Address);
        Assert.Equal(("Оля", "Керуючий", true, 3), (s.People[0].Name, s.People[0].JobTitle, s.People[0].Approved, s.People[0].Today));
        Assert.Equal(10, s.People[0].LastPrint!.Value.Minute);
        Assert.Equal("Без імені", s.People[1].Name);
        Assert.Null(s.People[1].LastPrint);
        Assert.Null(ShopStaff.Parse("null"));
    }

    [Fact]
    public void OnePaperQueueIsMain()
    {
        var queues = Printers.Windows([new WmiPrinter("Brother HL", Default: true), new WmiPrinter("Brother MFC"), new WmiPrinter("Godex G500")]);
        static string Main(IReadOnlyList<GodexPrinter> q) => q.Single(p => p.Kind == "a4" && p.IsDefault).Name;
        Assert.Equal("Brother MFC", Main(Printers.ForPaper(queues, "Brother MFC")));
        Assert.Equal("Brother HL", Main(Printers.ForPaper(queues, null)));
        Assert.Equal("Brother HL", Main(Printers.ForPaper(queues, "Видалений принтер")));
        Assert.DoesNotContain(Printers.ForPaper(Printers.Windows([new WmiPrinter("Godex G500")]), "x"), p => p.Kind == "a4");
    }
}
