int main() {
    int x = 12;
    {
        int x = x;
        (void)x;
    }
    return 0;
}
