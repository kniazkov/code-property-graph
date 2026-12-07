#include <cassert>
#include <stdexcept>
#include <string>

int main() {
    std::string s("abc");
    char buf[3];
    bool threw = false;
    try {
        s.copy(buf, 3, 10);
    } catch (std::out_of_range&) {
        threw = true;
    }
    assert(threw);
    return 0;
}
