#include <cassert>
#include <clocale>

int main() {
    std::setlocale(LC_ALL, "C");
    assert(std::localeconv() != 0);
    return 0;
}
