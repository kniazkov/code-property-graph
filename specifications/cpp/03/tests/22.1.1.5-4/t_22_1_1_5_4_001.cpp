#include <cassert>
#include <locale>

int main() {
    assert(std::locale::classic().name() == "C");
    return 0;
}
