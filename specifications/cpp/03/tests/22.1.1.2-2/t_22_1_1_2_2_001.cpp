#include <cassert>
#include <locale>

int main() {
    std::locale a;
    std::locale b;
    assert(a == b);
    return 0;
}
