#include <cassert>
#include <locale>

int main() {
    std::locale base("C");
    std::locale loc(base, "C", std::locale::ctype);
    assert(!loc.name().empty() == !base.name().empty());
    return 0;
}
