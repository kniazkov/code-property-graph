#include <cassert>
#include <bitset>
#include <string>

int main() {
    std::bitset<4> b(5UL);
    std::string s = b.to_string<char, std::char_traits<char>, std::allocator<char> >();
    assert(s == "0101");
    return 0;
}
