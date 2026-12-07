#include <cassert>
#include <string>

int main() {
    std::string base("abcdef");
    std::string s(base, 2, 3);
    assert(s.size() == 3);
    assert(s.capacity() >= s.size());
    assert(s == "cde");
    return 0;
}
