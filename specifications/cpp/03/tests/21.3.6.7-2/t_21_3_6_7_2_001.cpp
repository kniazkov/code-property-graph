#include <cassert>
#include <stdexcept>
#include <string>

int main() {
    std::string s("abc");
    bool threw = false;
    try {
        s.substr(10);
    } catch (std::out_of_range&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
