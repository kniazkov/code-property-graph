#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::unitbuf);
    std::nounitbuf(os);
    return ((os.flags() & std::ios_base::unitbuf) == 0) ? 0 : 1;
}
