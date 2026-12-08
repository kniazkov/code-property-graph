#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("q");
    std::istreambuf_iterator<char> it(is);
    char c = *it++;
    assert(c == 'q');
    return 0;
}
