#include <cassert>
#include <clocale>

int main() {
    const char* name = std::setlocale(LC_ALL, 0);
    assert(name != 0);
    return 0;
}
