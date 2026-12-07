#include <cassert>
#include <locale>
#include <stdexcept>

int main() {
    bool threw = false;
    try {
        std::locale loc((const char*)0);
    } catch (std::runtime_error&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
