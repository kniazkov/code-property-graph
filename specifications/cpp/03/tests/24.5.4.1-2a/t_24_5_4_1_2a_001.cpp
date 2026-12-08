#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::streambuf* sb = os.rdbuf();
    assert(sb != 0);
    std::ostreambuf_iterator<char> it(sb);
    *it = 'z';
    assert(os.str() == "z");
    return 0;
}
