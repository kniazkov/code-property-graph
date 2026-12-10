int f(int x) try {
    throw x;
} catch (int) {
    return x;
}
int main() {
    return (f(7) == 7) ? 0 : 1;
}
