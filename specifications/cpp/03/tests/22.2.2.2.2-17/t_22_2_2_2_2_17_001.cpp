#include <cassert>
#include <locale>
#include <sstream>

struct my_punct : std::numpunct<char> {
    char do_decimal_point() const { return ';'; }
};

int main() {
    std::locale loc(std::locale::classic(), new my_punct);
    std::ostringstream out;
    out.imbue(loc);
    out << 1.5;
    assert(out.str() == "1;5");
    return 0;
}
