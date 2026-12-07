#include <cassert>
#include <locale>
#include <sstream>
#include <string>

struct my_punct : std::numpunct<char> {
    char do_thousands_sep() const { return ','; }
    std::string do_grouping() const { return "\3"; }
};

int main() {
    std::locale loc(std::locale::classic(), new my_punct);
    std::ostringstream out;
    out.imbue(loc);
    out << 1234567;
    assert(out.str() == "1,234,567");
    return 0;
}
