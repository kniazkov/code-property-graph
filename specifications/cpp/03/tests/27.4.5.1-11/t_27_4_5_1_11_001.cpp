#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::showpoint);
    std::noshowpoint(os);
    return ((os.flags() & std::ios_base::showpoint) == 0) ? 0 : 1;
}
