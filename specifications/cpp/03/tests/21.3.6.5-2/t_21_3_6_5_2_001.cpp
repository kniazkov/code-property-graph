#include <cassert>
#include <string>

int main() {
    std::string s("aaab");
    assert(s.find_first_not_of(std::string("ab")) == std::string::npos);
    return 0;
}
