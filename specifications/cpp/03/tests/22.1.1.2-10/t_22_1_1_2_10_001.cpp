#include <cassert>
#include <locale>
#include <stdexcept>

int main() {
    bool threw = false;
    try {
        std::locale loc(std::locale::classic(), (const char*)0, std::locale::ctype);
    } catch (std::runtime_error&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
