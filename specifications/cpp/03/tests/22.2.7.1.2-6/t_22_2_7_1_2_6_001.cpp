#include <cassert>
#include <locale>
#include <string>

static bool g_closed = false;

struct my_messages : std::messages<char> {
    typedef std::messages<char>::catalog catalog;
    catalog do_open(const std::string&, const std::locale&) const { return 0; }
    std::string do_get(catalog, int, int, const std::string& d) const { return d; }
    void do_close(catalog) const { g_closed = true; }
};

int main() {
    std::locale loc(std::locale::classic(), new my_messages);
    const std::messages<char>& m = std::use_facet<std::messages<char> >(loc);
    my_messages::catalog c = m.open("x", loc);
    g_closed = false;
    m.close(c);
    assert(g_closed);
    return 0;
}
