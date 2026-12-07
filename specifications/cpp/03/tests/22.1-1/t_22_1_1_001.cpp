#include <cassert>
#include <locale>

int main() {
    assert(!std::locale::classic().name().empty());
    return 0;
}
