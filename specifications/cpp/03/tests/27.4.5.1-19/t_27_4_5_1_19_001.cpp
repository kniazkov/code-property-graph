#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::skipws);
    std::noskipws(os);
    return ((os.flags() & std::ios_base::skipws) == 0) ? 0 : 1;
}
