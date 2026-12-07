#include <cassert>
#include <stdexcept>
#include <string>

int main() {
    std::string base("abcdef");
    bool threw = false;
    try {
        std::string s(base, 10);
    } catch (std::out_of_range&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
