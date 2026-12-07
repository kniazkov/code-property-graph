#include <cassert>
#include <string>

int main() {
    std::string s("baaa");
    assert(s.find_last_not_of("a", std::string::npos, 1) == 0);
    return 0;
}
