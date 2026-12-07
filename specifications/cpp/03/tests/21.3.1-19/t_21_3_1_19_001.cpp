#include <cassert>
#include <string>

int main() {
    const char* p = "abc";
    std::string s;
    s = p;
    assert(s.size() == std::char_traits<char>::length(p));
    return 0;
}
