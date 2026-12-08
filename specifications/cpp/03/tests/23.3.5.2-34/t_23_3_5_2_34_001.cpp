#include <cassert>
#include <bitset>
#include <string>

int main() {
    std::bitset<4> b;
    std::string s = b.to_string<char, std::char_traits<char>, std::allocator<char> >();
    assert(s.size() == 4);
    return 0;
}
