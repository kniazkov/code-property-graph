#include <cassert>
#include <locale>

int main() {
    std::locale loc("C");
    assert(!loc.name().empty());
    return 0;
}
