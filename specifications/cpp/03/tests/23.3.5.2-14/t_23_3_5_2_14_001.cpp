#include <cassert>
#include <bitset>
#include <stdexcept>

int main() {
    std::bitset<4> a;
    bool thrown = false;
    try { a.set(4, true); } catch (const std::out_of_range&) { thrown = true; }
    assert(thrown);
    return 0;
}
