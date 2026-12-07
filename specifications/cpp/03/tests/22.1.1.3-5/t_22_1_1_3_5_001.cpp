#include <cassert>
#include <locale>

int main() {
    std::locale a("C");
    assert(a.name() == "C");
    std::locale b(a.name().c_str());
    assert(a == b);
    return 0;
}
