#include <cassert>
#include <locale>

int main() {
    std::locale a;
    std::locale b;
    const std::locale& r = (b = a);
    assert(&r == &b);
    return 0;
}
