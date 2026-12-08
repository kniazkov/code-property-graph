#include <cassert>
#include <bitset>
#include <stdexcept>
#include <string>

int main() {
    std::bitset<4> b;
    bool oor = false;
    try { b.set(4); } catch (const std::out_of_range&) { oor = true; }
    assert(oor);
    bool inv = false;
    try { std::bitset<4> c(std::string("12")); } catch (const std::invalid_argument&) { inv = true; }
    assert(inv);
    return 0;
}
