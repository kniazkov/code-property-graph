#include <cassert>
#include <locale>
#include <sstream>

int main() {
    std::locale loc = std::locale::classic();
    std::ostringstream out;
    out.imbue(loc);
    out << 1.5;
    assert(out.str() == "1.5");
    return 0;
}
