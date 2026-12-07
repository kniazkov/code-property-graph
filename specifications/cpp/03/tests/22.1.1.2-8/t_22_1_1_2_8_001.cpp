#include <cassert>
#include <locale>

int main() {
    std::locale a("C");
    std::locale b("");
    assert(!a.name().empty());
    (void)b;
    return 0;
}
