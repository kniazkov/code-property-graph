#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::showpos);
    os.unsetf(std::ios_base::showpos);
    return ((os.flags() & std::ios_base::showpos) == 0) ? 0 : 1;
}
