#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    assert(!loc.name().empty());
    return 0;
}
