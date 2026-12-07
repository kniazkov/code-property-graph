#include <cassert>
#include <locale>

int main() {
    std::locale a;
    std::locale b;
    b = a;
    assert(a == b);
    return 0;
}
