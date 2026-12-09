#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::unitbuf(os);
    return ((os.flags() & std::ios_base::unitbuf) != 0) ? 0 : 1;
}
