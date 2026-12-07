#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find_last_of("cb", std::string::npos, 2) == 5);
    return 0;
}
