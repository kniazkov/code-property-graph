#include <cassert>
#include <stdexcept>
#include <string>

int main() {
    std::string s;
    bool threw = false;
    try {
        s.resize(s.max_size());
    } catch (std::length_error&) {
        threw = true;
    } catch (...) {
        threw = true;
    }
    assert(threw);
    return 0;
}
