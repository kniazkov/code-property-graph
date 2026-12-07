#include <cassert>
#include <string>

int main() {
    const char* p = "cd";
    std::string s;
    s.assign(p);
    assert(s.size() == std::char_traits<char>::length(p));
    return 0;
}
