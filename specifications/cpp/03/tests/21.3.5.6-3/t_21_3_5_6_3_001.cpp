#include <cassert>
#include <stdexcept>
#include <string>

int main() {
    std::string s("abcdef");
    std::string t("XY");
    bool threw = false;
    try {
        s.replace(10, 1, t);
    } catch (std::out_of_range&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
