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
    std::istringstream in("1,23");
    in.imbue(loc);
    int v = 0;
    in >> v;
    assert(in.fail());
    return 0;
}
