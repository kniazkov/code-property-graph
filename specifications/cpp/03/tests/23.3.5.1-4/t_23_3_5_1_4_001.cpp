#include <cassert>
#include <bitset>
#include <stdexcept>
#include <string>

int main() {
    bool thrown = false;
    try { std::bitset<4> b(std::string("1"), 2); }
    catch (const std::out_of_range&) { thrown = true; }
    assert(thrown);
    return 0;
}
