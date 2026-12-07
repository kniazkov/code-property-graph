#include <cassert>
#include <string>

int main() {
    const char* p = "cd";
    std::string s("ab");
    s.append(p);
    assert(s.size() == 2 + std::char_traits<char>::length(p));
    return 0;
}
